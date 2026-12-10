#!/usr/bin/env python3
"""App tour on an emulator (owner 2026-12-10: «تحقق في كل التطبيق ... لقطات شاشة لكل جزء ... كل الاصول ... الاشعارات»).
Drives the debug APK with adb + uiautomator: every asset × horizon × «أملك سيولة / أملك أصلاً», the «ماذا أفعل؟» dialog,
«صفقاتنا», «سجل النتائج», settings, news, the chart, and the notifications. Writes out/NNN_name.png + out/NNN_name.txt
(every text on screen)."""
import os, re, subprocess, sys, time, xml.etree.ElementTree as ET
PKG = "com.goldaiquant.app"
OUT = sys.argv[1] if len(sys.argv) > 1 else "out"
os.makedirs(OUT, exist_ok=True)
N = [0]


def sh(*a, check=False):
    r = subprocess.run(["adb", *a], capture_output=True, text=True)
    return r.stdout


def dump():
    for _ in range(3):
        sh("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        x = sh("exec-out", "cat", "/sdcard/ui.xml")
        if x.strip().startswith("<?xml"):
            try:
                return ET.fromstring(x[x.index("<hierarchy"):])
            except Exception:
                pass
        time.sleep(1)
    return None


def nodes(root):
    out = []
    if root is None:
        return out
    for n in root.iter("node"):
        t = (n.get("text") or "") or (n.get("content-desc") or "")
        b = re.findall(r"\d+", n.get("bounds") or "")
        if t and len(b) == 4:
            x1, y1, x2, y2 = map(int, b)
            out.append((t, (x1 + x2) // 2, (y1 + y2) // 2))
    return out


def shot(name):
    N[0] += 1
    base = f"{OUT}/{N[0]:03d}_{name}"
    with open(base + ".png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    with open(base + ".txt", "w") as f:
        f.write("\n".join(t for t, _, _ in nodes(dump())))
    print("shot", base, flush=True)


def tap(text, exact=False, timeout=8, last=False):
    end = time.time() + timeout
    while time.time() < end:
        ns = [n for n in nodes(dump()) if (n[0].strip() == text if exact else text in n[0])]
        if ns:
            t, x, y = ns[-1] if last else ns[0]
            sh("shell", "input", "tap", str(x), str(y)); time.sleep(1.5)
            return True
        time.sleep(1)
    print("NOT FOUND:", text, "| on screen:", " · ".join(t for t, _, _ in nodes(dump()))[:400], flush=True)
    return False


def back():
    """Close a dialog with «إغلاق» when there is one; Back only otherwise; reopen the app if Back left it."""
    ns = nodes(dump())
    c = [n for n in ns if n[0].strip() in ("إغلاق", "رجوع", "←")]
    if c:
        sh("shell", "input", "tap", str(c[-1][1]), str(c[-1][2]))
    else:
        sh("shell", "input", "keyevent", "4")
    time.sleep(1.5)
    if not any("ماذا أفعل" in t or "الإعدادات" == t.strip() for t, _, _ in nodes(dump())):
        sh("shell", "am", "start", "-n", f"{PKG}/.MainActivity"); time.sleep(4)


def scroll_down():
    sh("shell", "input", "swipe", "540", "1800", "540", "700", "400"); time.sleep(1.2)


def wait_text(text, timeout=120):
    end = time.time() + timeout
    while time.time() < end:
        if any(text in t for t, _, _ in nodes(dump())):
            return True
        time.sleep(3)
    return False


ASSETS = ["XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE"]
H = [("HOURS", "ساعات"), ("WEEK", "أسبوع"), ("MONTH", "شهر")]
M = [("cash", "أملك سيولة"), ("hold", "أملك أصلاً")]


def main():
    sh("shell", "am", "start", "-n", f"{PKG}/.MainActivity"); time.sleep(5)
    print("ready:", wait_text("ماذا أفعل", 180), flush=True)
    print("token error on screen:", any("الرمز السري" in t for t, _, _ in nodes(dump())), flush=True)
    time.sleep(20)
    shot("home_first")
    for a in ASSETS:
        # asset picker: the pill with «/ USD»
        if tap("/ USD"):
            time.sleep(1)
            shot(f"{a}_picker") if a == "XAU" else None
            if not tap(a, exact=False, last=False):
                back()
            time.sleep(6)
        for hk, hl in H:
            tap(hl, exact=True)
            for mk, ml in M:
                tap(ml, exact=True)
                time.sleep(2)
                shot(f"{a}_{hk}_{mk}_home")
                scroll_down(); shot(f"{a}_{hk}_{mk}_home_lower")
                sh("shell", "input", "swipe", "540", "700", "540", "1900", "300"); time.sleep(1)
                if tap("ماذا أفعل"):
                    time.sleep(3); shot(f"{a}_{hk}_{mk}_what")
                    back()
    # other pages (gold)
    tap("/ USD"); tap("XAU"); time.sleep(4)
    scroll_down()
    if tap("صفقاتنا"):
        time.sleep(6); shot("ourtrades")
        for a in ["BTC", "SOL"]:
            tap(a, exact=True); time.sleep(1); shot(f"ourtrades_{a}")
        tap("معلقة"); shot("ourtrades_open")
        back()
    if tap("سجل النتائج"):
        time.sleep(6); shot("record"); scroll_down(); shot("record_2"); back()
    sh("shell", "input", "swipe", "540", "700", "540", "1900", "300")
    sh("shell", "input", "tap", "1000", "200"); time.sleep(4); shot("news_icon"); back()     # news (top-left in RTL)
    sh("shell", "input", "tap", "100", "200"); time.sleep(3); shot("settings"); scroll_down(); shot("settings_2")
    scroll_down(); shot("settings_3"); back()
    # the chart: tap the price card
    sh("shell", "input", "tap", "300", "650"); time.sleep(5); shot("chart"); scroll_down(); shot("chart_2"); back()
    # notifications: run the worker, then open the shade
    js = sh("shell", "dumpsys", "jobscheduler")
    ids = sorted(set(re.findall(r"JOB #u0a\d+/(\d+): [0-9a-f]+ " + PKG.replace(".", r"\."), js)))
    print("jobs", ids, flush=True)
    for j in ids:
        sh("shell", "cmd", "jobscheduler", "run", "-f", PKG, j)
    time.sleep(120)
    sh("shell", "cmd", "statusbar", "expand-notifications"); time.sleep(3); shot("notifications")
    scroll_down(); shot("notifications_2")
    sh("shell", "cmd", "statusbar", "collapse")
    with open(f"{OUT}/notifications_dump.txt", "w") as f:
        f.write(sh("shell", "dumpsys", "notification", "--noredact"))


if __name__ == "__main__":
    main()
