"""Lance l'appli dans l'émulateur, calcule un vrai trajet et prend des captures."""
import base64, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

PKG = "fr.gplroute"
os.makedirs("captures", exist_ok=True)


def adb(*a, texte=True):
    return subprocess.run(["adb", *a], capture_output=True, text=texte, timeout=90).stdout


def capture(nom):
    with open(f"captures/{nom}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", texte=False))
    if os.environ.get("PRINT_SCREENSHOTS") == "true":
        subprocess.run(["convert", f"captures/{nom}.png", "-resize", "540x", "-quality", "72", f"/tmp/{nom}.jpg"], check=True)
        print(f"@@{nom} " + base64.b64encode(open(f"/tmp/{nom}.jpg", "rb").read()).decode())


def noeuds():
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    x = adb("exec-out", "cat", "/sdcard/u.xml")
    try:
        return list(ET.fromstring(x[x.index("<?xml"):]).iter("node"))
    except Exception:
        return []


def chercher(motif, delai=30, champ=False):
    fin = time.time() + delai
    while time.time() < fin:
        for n in noeuds():
            t = n.get("text") or ""
            d = n.get("content-desc") or ""
            if re.search(motif, t) or re.search(motif, d):
                if not champ or n.get("class", "").endswith("EditText"):
                    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
                    return (x1 + x2) // 2, (y1 + y2) // 2
        time.sleep(1)
    return None


def toucher(motif, **k):
    p = chercher(motif, **k)
    if not p:
        capture("echec")
        journal = adb("logcat", "-d", "-b", "crash")
        sys.exit(f"Introuvable à l'écran : {motif}\n{journal[-4000:]}")
    adb("shell", "input", "tap", str(p[0]), str(p[1]))
    time.sleep(1)


adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")
if not chercher("Trouver où faire le plein", delai=60):
    capture("echec")
    sys.exit("L'appli ne démarre pas\n" + adb("logcat", "-d", "-b", "crash")[-4000:])
capture("1-accueil")

for libelle, ville in (("^Départ$", "Marseille"), ("^Arrivée$", "Gap")):
    toucher(libelle, champ=True)
    adb("shell", "input", "text", ville)
    time.sleep(3)
    toucher(r"commune$", delai=20)
capture("2-rempli")
toucher("Trouver où faire le plein")
ok = chercher("km de GPL à l'arrivée|Passage à l'essence", delai=150)
time.sleep(6)
capture("3-resultat")
if not ok:
    sys.exit("Le calcul n'a pas abouti\n" + "\n".join(filter(None, (n.get("text") for n in noeuds()))))
for i in (4, 5):
    adb("shell", "input", "swipe", "540", "1900", "540", "700", "500")
    time.sleep(2)
    capture(f"{i}-suite")
print("\n".join(filter(None, (n.get("text") for n in noeuds()))))
