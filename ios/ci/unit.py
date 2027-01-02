"""unit.py <program with the tests>: runs every class on its own on a simulator, so one that crashes or hangs doesn't stop the rest."""
import json, re, subprocess, sys, time, glob, os
from concurrent.futures import ThreadPoolExecutor
os.environ["SIMCTL_CHILD_ARVIO_FILES"] = os.path.abspath("core/build/prepared/resources/android")
exe = os.path.abspath(sys.argv[1]); ends = time.time() + 40 * 60
devs = json.loads(subprocess.check_output(["xcrun", "simctl", "list", "-j", "devices", "available"]))["devices"]
dev = [d["udid"] for r in sorted(devs) if "iOS" in r for d in devs[r] if "iPhone" in d["name"]][-1]
subprocess.run(["xcrun", "simctl", "bootstatus", dev, "-b"], stdout=subprocess.DEVNULL)

def run(*a, t=150, home="list"):
    # Every class has a home of its own: they run next to each other and wipe what they find.
    home = os.path.abspath(f"build/homes/{home}"); os.makedirs(home, exist_ok=True)
    p = subprocess.Popen(["xcrun", "simctl", "spawn", dev, exe, *a], env={**os.environ, "SIMCTL_CHILD_CFFIXED_USER_HOME": home}, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    try:
        return p.communicate(timeout=t)[0].decode(errors="replace"), p.returncode
    except subprocess.TimeoutExpired:
        subprocess.run(["pkill", "-f", a[-1]]); p.kill()
        return p.communicate()[0].decode(errors="replace"), "timeout"

suites = {}; cur = None
for l in run("--ktest_list_tests")[0].split("\n"):
    if re.match(r"\S.*\.$", l): cur = suites.setdefault(l[:-1], [])
    elif l.startswith("  ") and cur is not None: cur.append(l.split("#")[0].strip())

# ci/unit.txt: an expression for the classes to run; empty for all.
only = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "unit.txt")).read().strip()
suites = {k: v for k, v in suites.items() if re.search(only, k)}

def short(log):
    ls = [l for l in log if l.strip()]
    at = [re.sub(r"^\s*at \d+\s+\S+\s+0x\S+\s+", "", l) for l in ls if re.search(r"#?(com\.arflix|arvio|java|okhttp3|androidx|android|com\.google)\.", l) and " at " in " " + l.strip()[:3] + " "]
    return " ".join(ls[:3])[:420] + " | " + " < ".join(a[:150] for a in at[:4])

def suite(x):
    name, todo = x; done = []
    while todo and time.time() < ends:
        out, code = run("--ktest_logger=GTEST", "--ktest_filter=" + ":".join(f"{name}.{t}" for t in todo), home=name) if done else run("--ktest_logger=GTEST", f"--ktest_filter={name}.*", home=name)
        now = None; log = []
        for l in out.split("\n"):
            m = re.match(r"\[\s*(RUN|OK|FAILED)\s*\] (.+?)(?: \(\d+ ms\))?$", l)
            if not m or not m[2].startswith(name + "."): log.append(l); continue
            t = m[2][len(name) + 1:]
            if m[1] == "RUN": now = t; log = []
            elif t in todo:
                done.append((name, t, m[1] == "OK", short(log), log)); todo = [y for y in todo if y != t]; now = None
        if now in todo:
            done.append((name, now, False, f"CRASH {code}: " + short(log), log)); todo = [y for y in todo if y != now]
        elif todo and code not in (0, 1) or not out.strip():
            done.append((name, todo[0], False, f"CRASH {code}", [])); todo = todo[1:]
        elif todo: break
    return done

with ThreadPoolExecutor(3) as p: res = [r for l in p.map(suite, suites.items()) for r in l]
bad = [r for r in res if not r[2]]
print(f"RESULT {len(res)} tests in {len(suites)} classes, {len(bad)} failed")
for n, t, _, w, log in bad: print(f"FAIL {n.split('.')[-1]}.{t}: {w}"[:900])
# What the app said before one of its own pages failed.
for n, t, _, w, log in bad[:12]:
    if n.startswith("arvio.test"): print(f"== log {n}.{t}"); print("\n".join(l[:600] for l in log[-70:]))
time.sleep(5)
here = os.path.dirname(os.path.abspath(__file__)); seen = set()
for c in sorted(glob.glob(os.path.expanduser("~/Library/Logs/DiagnosticReports/test*.ips")))[:60]:
    o = subprocess.run([sys.executable, here + "/crash.py", c], capture_output=True, text=True).stdout.split("\n")
    k = "\n".join(o[2:9])
    if k not in seen and len(seen) < 12: seen.add(k); print("== crash", "\n".join(o[:26]))
