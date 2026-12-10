package ru.lixiang.catalog;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class SplitInstaller extends BroadcastReceiver {
    static List<ZipEntry> parts(Context context, ZipFile zip) throws IOException {
        return SplitArchive.select(zip, Build.SUPPORTED_ABIS, context.getResources().getDisplayMetrics().densityDpi);
    }

    static void install(Context context, File file, String blob, String packageName) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        try (ZipFile zip = new ZipFile(file)) {
            List<ZipEntry> selected = parts(context, zip);
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(packageName);
            long bytes = 0;
            for (ZipEntry part : selected) bytes += part.getSize();
            params.setSize(bytes);
            if (Build.VERSION.SDK_INT >= 31)
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
            int id = installer.createSession(params);
            try (PackageInstaller.Session session = installer.openSession(id)) {
                for (ZipEntry part : selected) {
                    try (OutputStream out = session.openWrite(part.getName(), 0, part.getSize())) {
                        SplitArchive.copy(zip, part, out);
                        session.fsync(out);
                    }
                }
                Intent result = new Intent(context, SplitInstaller.class).putExtra("blob", blob);
                int flags = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
                session.commit(PendingIntent.getBroadcast(context, id, result, flags).getIntentSender());
            } catch (IOException | RuntimeException e) {
                installer.abandonSession(id);
                throw e;
            }
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        StoreModel.get(context).installResult(intent);
    }
}
