#!/usr/bin/env python3
"""Install the approved DiPlay build from CaRuStore on the local CarMedia emulator."""
import argparse
import hashlib
import hmac
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile

STORE = "ru.vorobyevie.l7store"
RECEIVER = STORE + "/ru.lixiang.catalog.EmulatorInstaller"
STORE_CERT = "a480e4369a87de0014c94a36a00f4fb33b8d7d812976a91b055f37fb1e2677c7"
DIPLAY = "com.shihab.diplay.lixiang"
BLOB = "296a8f48d0aec2fa0319fc51fc9390882ed838b8"
SHA256 = "4c64f86adfea10a95aaef764ae4c8760cae846e7ea024f39bcbafecf8c831697"
SIZE = 19_871_869
SERIAL = "emulator-5554"


def execute(*args, timeout=30):
    try:
        p = subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, timeout=timeout)
    except subprocess.TimeoutExpired as exc:
        operation = "подключение CaRuStore" if "broadcast" in args else " ".join(args[3:5]) or Path(args[0]).name
        raise RuntimeError("Время ожидания истекло: " + operation) from exc
    if p.returncode:
        # A pairing broadcast contains a temporary token. Never print its arguments or output.
        if "broadcast" in args:
            raise RuntimeError("CaRuStore не принял подключение.")
        raise RuntimeError((p.stderr.strip() or p.stdout.strip() or "Ошибка команды")[-550:])
    return p.stdout.strip()


def verify_store(adb, sdk, user, directory):
    apk_paths = adb("shell", "pm", "path", "--user", user, STORE).splitlines()
    base = next((p[8:] for p in apk_paths if p.startswith("package:") and p.endswith("/base.apk")), None)
    if not base:
        raise RuntimeError("Установите CaRuStore 1.0.3 или новее в текущем профиле.")
    signers = [p for p in (sdk / "build-tools").glob("*/apksigner") if re.fullmatch(r"[\d.]+", p.parent.name)]
    if not signers:
        raise RuntimeError("Нужен apksigner из Android SDK Build-Tools.")
    signer = max(signers, key=lambda p: tuple(map(int, p.parent.name.split("."))))
    local = directory / "store.apk"
    adb("pull", base, str(local))
    certs = execute(str(signer), "verify", "--print-certs", str(local))
    if re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([\da-f]+)$", certs, re.M) != [STORE_CERT]:
        raise RuntimeError("Подпись установленного CaRuStore отличается от подписи выпусков этого магазина.")


def install(connection, adb, user, token, apk):
    connection.settimeout(12)
    with connection.makefile("rb") as source:
        if not hmac.compare_digest(source.readline(128), f"{token} {BLOB}\n".encode("ascii")):
            return False
        digest = hashlib.sha256()
        remaining = SIZE
        with apk.open("wb") as target:
            while remaining:
                data = source.read(min(65536, remaining))
                if not data:
                    raise ValueError("Передача APK прервана.")
                digest.update(data)
                target.write(data)
                remaining -= len(data)
        if digest.hexdigest() != SHA256:
            raise ValueError("Контрольная сумма APK отличается от опубликованной.")
    if adb("shell", "am", "get-current-user") != user:
        raise ValueError("Активный профиль эмулятора изменился.")
    result = adb("install", "-r", "--user", user, str(apk), timeout=70)
    if "Success" not in result.splitlines():
        raise RuntimeError("Android не подтвердил установку.")
    if "package:" + DIPLAY not in adb("shell", "pm", "list", "packages", "--user", user, DIPLAY).splitlines():
        raise RuntimeError("DiPlay отсутствует в списке пакетов выбранного профиля.")
    connection.sendall(b"OK\n")
    print(f"DiPlay 0.2.22-l7 установлен в профиль {user}.", flush=True)
    return True


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--once", action="store_true", help="закрыть соединение после успешной установки")
    args = parser.parse_args()
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or Path.home() / "Library/Android/sdk")
    binary = sdk / "platform-tools/adb"
    adb_path = str(binary) if binary.is_file() else shutil.which("adb")
    if not adb_path:
        raise RuntimeError("Не найден Android SDK. Укажите ANDROID_HOME.")

    def adb(*command, timeout=30):
        return execute(adb_path, "-s", SERIAL, *command, timeout=timeout)

    if (adb("shell", "getprop", "ro.kernel.qemu") != "1" or
            adb("shell", "getprop", "ro.product.model") != "CarMedia Playground (Lixiang L7 HU)"):
        raise RuntimeError("Требуется запущенный эмулятор CarMedia Lixiang L7.")
    user = adb("shell", "am", "get-current-user")
    if not user.isdecimal():
        raise RuntimeError("Не удалось определить профиль эмулятора.")
    token = secrets.token_hex(32)
    with tempfile.TemporaryDirectory(prefix="carustore-l7-") as work, socket.socket() as server:
        directory = Path(work)
        verify_store(adb, sdk, user, directory)
        server.bind(("127.0.0.1", 0))
        server.listen(2)
        server.settimeout(5)
        port = adb("reverse", "tcp:0", f"tcp:{server.getsockname()[1]}")
        if not port.isdecimal():
            raise RuntimeError("ADB не смог открыть локальный канал в эмулятор.")
        broadcast = ("shell", "am", "broadcast", "--user", user, "--receiver-foreground", "--include-stopped-packages", "-n", RECEIVER)
        try:
            result = adb(*broadcast, "-a", STORE + ".CONNECT", "--ei", "port", port, "--es", "blob", BLOB, "--es", "token", token)
            if "result=-1" not in result:
                raise RuntimeError("Обновите CaRuStore в этом профиле до версии 1.0.3 или новее.")
            print(f"CaRuStore подключён. Профиль {user}, разрешён DiPlay L7 0.2.22. Нажмите «Установить» в каталоге. Ctrl+C завершает сеанс.", flush=True)
            while True:
                try:
                    conn, _ = server.accept()
                except socket.timeout:
                    if adb("shell", "am", "get-current-user", timeout=5) != user:
                        break
                    continue
                with conn:
                    try:
                        if install(conn, adb, user, token, directory / "DiPlay.apk") and args.once:
                            break
                    except (ValueError, RuntimeError, OSError, subprocess.TimeoutExpired) as exc:
                        message = "Истекло время установки." if isinstance(exc, subprocess.TimeoutExpired) else str(exc)
                        print(message, file=sys.stderr, flush=True)
                        try:
                            conn.sendall((message.replace("\n", " ")[:450] + "\n").encode())
                        except OSError:
                            pass
        finally:
            for command in [(*broadcast, "-a", STORE + ".DISCONNECT", "--es", "token", token), ("reverse", "--remove", "tcp:" + port)]:
                try:
                    adb(*command, timeout=5)
                except (RuntimeError, subprocess.TimeoutExpired):
                    pass


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
    except subprocess.TimeoutExpired:
        sys.exit("Эмулятор не ответил вовремя.")
    except (RuntimeError, OSError) as exc:
        sys.exit(str(exc))
