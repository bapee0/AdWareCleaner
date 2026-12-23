"""Prueba la app en un emulador: análisis, giro, cancelar, borrar, conservar, rastreo e informe."""
import html, json, os, re, subprocess, sys, time

PKG = "app.adwarecleaner"
APKS, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
fallos = []


def adb(cmd, t=120):
    r = subprocess.run("adb " + cmd, shell=True, capture_output=True, text=True, timeout=t)
    return (r.stdout + r.stderr).strip()


def ui():
    xml = ""
    for _ in range(6):
        adb("shell uiautomator dump /sdcard/u.xml")
        xml = adb("shell cat /sdcard/u.xml")
        if "<node" in xml:
            break
        time.sleep(1)
    out = []
    for m in re.finditer(r"<node [^>]*>", xml):
        def g(k):
            f = re.search(r' %s="([^"]*)"' % k, m[0])
            return html.unescape(f[1]) if f else ""
        t = g("text") or g("content-desc")
        if t:
            out.append((t, [int(n) for n in re.findall(r"\d+", g("bounds"))]))
    return out


def textos():
    return [t for t, _ in ui()]


def bajar():
    adb("shell input swipe 500 1500 500 900 400"); time.sleep(1)


def arriba():
    for _ in range(5):
        adb("shell input swipe 500 800 500 1900 150")
    time.sleep(1)


def tocar(texto, junto_a=None, vueltas=6):
    """Pulsa un texto. Con junto_a, el que queda justo debajo de ese otro texto."""
    for _ in range(vueltas):
        nodos = ui()
        ys = [b[1] for t, b in nodos if t == junto_a]
        ops = [b for t, b in nodos if t.lower() == texto.lower() and (not junto_a or (ys and b[1] > ys[0]))]
        if ops:
            b = min(ops, key=lambda b: b[1])
            adb(f"shell input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}")
            time.sleep(1.5)
            return True
        bajar()
    ok(False, f"no aparece el botón {texto!r} {junto_a or ''}")
    return False


def ok(cond, que):
    print(("OK    " if cond else "FALLO ") + que, flush=True)
    if not cond:
        fallos.append(que)


def guardado(clave):
    xml = adb(f"shell run-as {PKG} cat shared_prefs/historial.xml")
    m = re.search(r'<string name="%s">(.*?)</string>' % clave, xml, re.S)
    return [x["pkg"] for x in json.loads(html.unescape(m[1]))] if m else []


def instalada(p):
    return f"package:{p}" in adb("shell pm list packages com.fake").split()


def girar(n):
    adb(f"shell settings put system user_rotation {n}"); time.sleep(3)


def foto(n):
    adb("shell screencap -p /sdcard/s.png"); adb(f"pull /sdcard/s.png {OUT}/{n}.png")


for f in sorted(os.listdir(APKS)):
    ok("Success" in adb(f"install {APKS}/{f}", 300), f"instalar {f}")
adb(f"shell appops set {PKG} GET_USAGE_STATS allow")
adb("shell settings put system accelerometer_rotation 0")
adb("logcat -c")
adb("shell am start -n com.fake.boost/app.adwarecleaner.MainActivity"); time.sleep(4)
adb("shell input keyevent HOME"); time.sleep(1)
adb(f"shell am start -W -n {PKG}/app.adwarecleaner.MainActivity"); time.sleep(3)
foto("1-inicio")

tocar("Escanear dispositivo"); time.sleep(6)
t = textos(); foto("2-resultados")
ok("5 amenazas detectadas" in t, "detecta las 5 de riesgo alto")
ok("Eliminar" in t, "el primer Eliminar se ve sin bajar")
vistos = set(t)
for _ in range(6):
    bajar(); vistos |= set(textos())
for p in ["cleaner", "boost", "clon", "doble", "blanco", "lector"]:
    ok(f"com.fake.{p}" in vistos, f"sale com.fake.{p}")
ok("com.fake.normal" not in vistos, "no marca la app normal")
ok("Icono: Phone Cleaner" in vistos, "enseña el nombre del icono")
ok("(sin nombre)" in vistos, "enseña la app en blanco")

girar(1); arriba(); ok(any("riesgo alto" in x for x in textos()), "girar no pierde el análisis"); girar(0)

arriba(); tocar("Eliminar", "com.fake.cleaner"); tocar("Cancel"); time.sleep(12)
ok(instalada("com.fake.cleaner") and not guardado("items"), "cancelar no apunta nada")

arriba(); tocar("Eliminar", "com.fake.cleaner"); girar(1); tocar("OK"); time.sleep(5); girar(0)
ok(not instalada("com.fake.cleaner") and guardado("items") == ["com.fake.cleaner"], "borrar girando con el diálogo abierto")

arriba(); tocar("Conservar", "com.fake.lector"); time.sleep(2)
ok(guardado("kept") == ["com.fake.lector"], "conservar se guarda")

tocar("Rastrear"); time.sleep(4); t = textos(); foto("3-rastrear")
ok("com.fake.boost" in t, "rastrear ve la app abierta antes")

tocar("Detectar"); time.sleep(2); arriba()
tocar("Eliminar las 4 de riesgo alto")
for _ in range(4):
    time.sleep(2); tocar("OK", vueltas=2)
time.sleep(6); arriba(); t = textos(); foto("4-limpio")
ok(sorted(guardado("items")) == [f"com.fake.{p}" for p in ["blanco", "boost", "cleaner", "clon", "doble"]], "las 5 en el historial")
ok("¡Móvil limpio!" in t, "móvil limpio con una app conservada")

tocar("Generar informe para el cliente"); time.sleep(1); foto("5-informe")
tocar("Cliente (opcional)")
adb("shell input text Prueba"); adb("shell input keyevent BACK"); time.sleep(1)
tocar("Notas (opcional)")
palabras = [f"palabra{i}" for i in range(40)]
for i in range(0, 40, 5):
    adb("shell input text " + "%s".join(palabras[i:i + 5]) + "%s"); time.sleep(2)
escritas = re.findall(r"palabra\d+", " ".join(textos()))
ok(len(escritas) == 40, "las notas se escriben enteras")
adb("shell input keyevent BACK"); time.sleep(1)
tocar("Generar PDF"); time.sleep(4)
tocar("SAVE", vueltas=1); time.sleep(5)
pdf = adb("shell ls /sdcard/Download/ | grep informe_adware").split("\n")[0].strip()
adb(f"pull /sdcard/Download/{pdf} {OUT}/informe.pdf")
txt = subprocess.run(["pdftotext", "-layout", f"{OUT}/informe.pdf", "-"], capture_output=True, text=True).stdout
print(txt)
ok("Apps eliminadas (5)" in txt and "Revisadas y conservadas (1)" in txt, "el PDF tiene las dos tablas")
ok(re.findall(r"palabra\d+", txt) == palabras, "las notas del PDF salen completas")

log = adb("logcat -d -s AndroidRuntime:E")
ok("FATAL" not in log, "sin cierres inesperados")
if "FATAL" in log:
    print(log[-4000:])
print(f"\n{len(fallos)} fallos"); [print(" -", f) for f in fallos]
sys.exit(bool(fallos))
