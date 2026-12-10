package ru.lixiang.catalog;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Pairs the emulator with the local Mac helper. The receiver requires the shell's DUMP permission. */
public final class EmulatorInstaller extends BroadcastReceiver {
    private static SharedPreferences pairing(Context context) {
        return context.getSharedPreferences("emulator_installer", Context.MODE_PRIVATE);
    }

    static boolean isCarMedia() {
        return "ranchu".equals(Build.HARDWARE) && "CarMedia Playground (Lixiang L7 HU)".equals(Build.MODEL);
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!isCarMedia()) return;
        String token = intent.getStringExtra("token");
        if (token == null || !token.matches("[0-9a-f]{64}")) return;
        SharedPreferences prefs = pairing(context);
        if ("ru.vorobyevie.l7store.DISCONNECT".equals(intent.getAction())) {
            if (token.equals(prefs.getString("token", ""))) prefs.edit().clear().apply();
            return;
        }
        int port = intent.getIntExtra("port", 0);
        String blob = intent.getStringExtra("blob");
        if (!"ru.vorobyevie.l7store.CONNECT".equals(intent.getAction()) || port <= 0 || port > 65535
                || blob == null || !blob.matches("[0-9a-f]{40}")) return;
        prefs.edit().putString("token", token).putInt("port", port).putString("blob", blob).apply();
        setResultCode(android.app.Activity.RESULT_OK);
    }

    static boolean available(Context context, CatalogEntry entry) {
        return isCarMedia() && entry.blob.equals(pairing(context).getString("blob", ""));
    }

    static void install(Context context, CatalogEntry entry, File apk) throws IOException {
        if (!available(context, entry)) throw new IOException("Откройте установщик CarMedia на Mac.");
        if (!apk.isFile() || apk.length() != entry.bytes) throw new IOException("Повторите загрузку APK.");
        SharedPreferences prefs = pairing(context);
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", prefs.getInt("port", 0)), 2500);
            socket.setSoTimeout(90000);
            OutputStream out = socket.getOutputStream();
            String header = prefs.getString("token", "") + " " + entry.blob + "\n";
            out.write(header.getBytes(StandardCharsets.US_ASCII));
            try (InputStream input = new FileInputStream(apk)) {
                byte[] buffer = new byte[65536];
                for (int n; (n = input.read(buffer)) != -1;) out.write(buffer, 0, n);
            }
            ByteArrayOutputStream reply = new ByteArrayOutputStream();
            InputStream response = new BufferedInputStream(socket.getInputStream());
            int next;
            while ((next = response.read()) != -1 && next != '\n' && reply.size() < 2048) reply.write(next);
            if (next != '\n') throw new IOException("Mac не подтвердил установку.");
            String result = reply.toString("UTF-8");
            if (!"OK".equals(result)) throw new IOException(result);
        } catch (java.net.ConnectException e) {
            throw new IOException("Подключите установщик CarMedia на Mac и повторите.", e);
        }
    }
}
