"""Counts the results of the unit tests and prints what failed."""
import sys, xml.etree.ElementTree as E
from pathlib import Path
n = bad = 0; out = []
for f in sorted(Path(sys.argv[1]).glob("*.xml")):
    for c in E.parse(f).getroot().iter("testcase"):
        n += 1; x = c.find("failure")
        if x is not None:
            bad += 1; t = (x.text or x.get("message") or "").strip().split("\n")
            at = [l.strip() for l in t[1:] if "com.arflix" in l or "arvio." in l or "java." in l][:3]
            out.append(f"FAIL {c.get('classname').split('.')[-1]}.{c.get('name').split('[')[0]}: {t[0][:300]} | " + " < ".join(a[-110:] for a in at))
print(f"RESULT {n} tests, {bad} failed"); print("\n".join(out))
