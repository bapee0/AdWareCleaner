import subprocess,time,re,html,base64
P="app.adwarecleaner"
def sh(c,t=90): 
    r=subprocess.run("adb "+c,shell=True,capture_output=True,text=True,timeout=t); return (r.stdout+r.stderr).strip()
def ui():
    for _ in range(5):
        sh("shell uiautomator dump /sdcard/u.xml"); x=sh("shell cat /sdcard/u.xml")
        if "<node" in x: break
        time.sleep(1)
    out=[]
    for m in re.finditer(r'<node [^>]*>',x):
        g=lambda k:(re.search(r'(?:^| )%s="([^"]*)"'%k,m[0]) or [0,""])[1]
        t=html.unescape(g("text") or g("content-desc"))
        if t: out.append((t,list(map(int,re.findall(r'\d+',g("bounds"))))))
    return out
def show(tag): 
    u=ui(); print("##",tag,"|"," / ".join(t for t,_ in u),flush=True); return u
def tap(txt,n=0,scroll=0):
    for _ in range(scroll+1):
        h=[b for t,b in ui() if t.lower()==txt.lower()]
        if len(h)>n:
            b=h[n]; sh(f"shell input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(1.5); return True
        if scroll: sh("shell input swipe 500 1700 500 900 300"); time.sleep(1)
    print("!! no encontrado:",txt,flush=True); return False
def hist(): return sh(f"shell run-as {P} cat shared_prefs/historial.xml")
def shot(n):
    sh("shell screencap -p /sdcard/s.png"); sh(f"pull /sdcard/s.png /tmp/{n}.png")
    subprocess.run(f"convert /tmp/{n}.png -resize 360x -quality 60 /tmp/{n}.jpg",shell=True)
    try: print(f"IMG:{n}:"+base64.b64encode(open(f"/tmp/{n}.jpg","rb").read()).decode(),flush=True)
    except Exception as e: print("sin captura",e)
for a in ["real","d1","d2","d3","d4","d5"]: print(a,sh(f"install /tmp/apks/{a}.apk",200),flush=True)
sh(f"shell appops set {P} GET_USAGE_STATS allow")
sh("logcat -c")
sh("shell am start -n com.fake.boost/app.adwarecleaner.MainActivity"); time.sleep(4); sh("shell input keyevent HOME"); time.sleep(1)
print(sh(f"shell am start -W -n {P}/app.adwarecleaner.MainActivity")); time.sleep(3)
show("inicio"); tap("Escanear dispositivo"); time.sleep(6); show("tras escanear"); shot("escaneo")
sh("shell input swipe 500 1900 500 700 300"); time.sleep(1); show("lista"); shot("lista")
sh("shell settings put system accelerometer_rotation 0"); sh("shell settings put system user_rotation 1"); time.sleep(4)
show("girado"); sh("shell settings put system user_rotation 0"); time.sleep(3); show("vuelto")
print("== cancelar"); tap("Eliminar",0,3); show("dialogo"); 
tap("Cancel"); time.sleep(12); print("HIST tras cancelar:",hist(),flush=True)
print("== borrar girando con el dialogo abierto"); tap("Eliminar",0,3); sh("shell settings put system user_rotation 1"); time.sleep(3); tap("OK"); time.sleep(5); sh("shell settings put system user_rotation 0"); time.sleep(3)
print("HIST tras borrar:",hist(),flush=True); print(sh("shell pm list packages com.fake"))
print("== rastrear"); tap("Rastrear"); time.sleep(4); show("rastreo"); shot("rastreo")
print("== eliminar todas"); tap("Detectar"); time.sleep(2)
for _ in range(3): sh("shell input swipe 500 700 500 1900 200")
time.sleep(1); u=ui(); b=[t for t,_ in u if t.startswith("Eliminar las")]; print(b)
if b:
    tap(b[0])
    for _ in range(4):
        time.sleep(2)
        if not tap("OK"): break
time.sleep(6); show("final"); shot("final"); print(sh("shell pm list packages com.fake")); print("HIST final:",hist())
print("== tiempos y errores"); print(sh("logcat -d -s AndroidRuntime:E ActivityTaskManager:W Choreographer:I")[-3500:])
