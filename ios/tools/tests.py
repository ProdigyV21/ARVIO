#!/usr/bin/env python3
"""Makes the Android app's own unit tests ready to run on iOS: all that don't lean on a mock library or the inside of Android's own player."""
import argparse, fnmatch, re, shutil, sys
from pathlib import Path
import prepare

HERE = Path(__file__).resolve().parent
ROOTS = [prepare.APP / "test/java", prepare.APP / "test/kotlin", prepare.APP / "testSideload/java", prepare.APP / "testSideload/kotlin"]
NEEDS = re.compile(r"mockk|withWebSocketUpgrade|androidx\.test|java\.lang\.reflect|javaClass\.classLoader|::class\.java\.getResource|getDeclared(Method|Field)|objenesis|java\.text\.Bidi|DocumentBuilderFactory|app\.cash\.turbine|com\.squareup\.moshi|XZOutputStream|File\(\"(src|\.\.|app)")
# With Robolectric's Android stand-in, only what this app has itself can be tried: not Google's player or a page on a screen.
ROBO_NEEDS = re.compile(r"create(Android)?ComposeRule|media3\.(extractor|exoplayer|database)|shadowOf\((application|context)|SimpleCache")

ASSERTS = "assertEquals assertNotEquals assertTrue assertFalse assertNull assertNotNull assertSame assertNotSame assertArrayEquals assertThrows fail".split()


def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--out", required=True); out = Path(ap.parse_args().out)
    shutil.rmtree(out, ignore_errors=True)
    exclude = [l.split("#")[0].strip() for l in (HERE / "tests-exclude.txt").read_text().splitlines()]
    exclude = [e for e in exclude if e]
    made = skipped = tests = 0
    for root in ROOTS:
        for p in sorted(root.rglob("*.kt")) if root.exists() else []:
            rel = p.relative_to(root).as_posix(); s = p.read_text()
            if NEEDS.search(s) or any(fnmatch.fnmatch(rel, e) for e in exclude):
                skipped += s.count("@Test"); continue
            robo = "RobolectricTestRunner" in s
            if robo and ROBO_NEEDS.search(s): skipped += s.count("@Test"); continue
            s = prepare.transform(rel, s)
            if robo:
                s = re.sub(r"^import org\.robolectric\.(RobolectricTestRunner|annotation\..*)\n", "", s, flags=re.M)
                s = re.sub(r"^@(Config|ConscryptMode|GraphicsMode)\((?:[^()]|\([^()]*\))*\)\n", "", s, flags=re.M)
                s = re.sub(r"^((?:internal )?class \w+Tests? *(?:\([^)]*\))?[^{\n]*\{)", r"\1\n    @kotlin.test.BeforeTest fun freshPhone() = org.robolectric.RuntimeEnvironment.fresh()\n", s, flags=re.M)
            s = s.replace("import org.junit.Assert.*\n", "".join(f"import org.junit.Assert.{n}\n" for n in ASSERTS))
            s = re.sub(r"kotlin\.system\.(measureTimeMillis|measureNanoTime)", r"org.junit.\1", s)
            s = re.sub(r"^.*\.setSoLinger\(.*\n", "", s, flags=re.M)
            s = re.sub(r"(?<![\w.])assert\(", "org.junit.Assert.assertTrue(", s)
            s = re.sub(r"PreferenceDataStoreFactory\.create\((.*?)produceFile = \{ (.+?) \}\)", r"PreferenceDataStoreFactory.createWithPath(\1produceFile = { okio.Path.Companion.run { \2.absolutePath.toPath() } })", s)
            # The names of Android and Java say less about null, and a few are only needed here.
            for a, b in (("reader.readLine().", "reader.readLine()!!."), ("Files.createTempDirectory(\"rec\").toFile()", "org.junit.rules.TemporaryFolder().root"), ("import java.nio.file.Files\n", ""),
                         ("inline fun <reified T> api(", "inline fun <reified T : Any> api("), ("PlaybackException.fromBundle(error.toBundle())", "error")): s = s.replace(a, b)
            used = {}
            def name(m):
                n = re.sub(r"\W+", "_", m.group(1), flags=re.ASCII).strip("_") or "test"
                if n[0].isdigit(): n = "test_" + n
                used[n] = used.get(n, 0) + 1
                return f"fun {n}{'' if used[n] == 1 else used[n]}("
            s = re.sub(r"fun `([^`]+)`\(", name, s)
            # What a test throws on purpose is checked by a wrapper.
            s = re.sub(r"@Test\(expected = ([\w.]+)::class\)(\s+)fun (\w+)\(\)( = (?:runBlocking|runTest)(?:<Unit>)?)? \{", r"@Test\2fun \3() { org.junit.Assert.assertThrows(\1::class.java) { expected_\3() } }\2private fun expected_\3()\4 {", s)
            s = re.sub(r"@Test\([^)]*\)", "@Test", s)
            s = re.sub(r"^@RunWith\(.*\)\n", "", s, flags=re.M)
            s = re.sub(r"^import org\.junit\.runner\..*\n", "", s, flags=re.M)
            for e in exclude:
                if e.startswith(rel + "::"):
                    s, k = re.subn(rf"@Test(\s+(?:private )?fun {e.split('::')[1]}\()", r"\1", s)
                    if k != 1: sys.exit(f"tests-exclude.txt: no test {e}")
                    skipped += 1
            tests += s.count("@Test"); made += 1
            t = out / rel; t.parent.mkdir(parents=True, exist_ok=True); t.write_text(s)
    # Every page's model of the app opens once, in the running app, each in a class (so a process) of its own.
    vms = []
    for p in sorted([*(prepare.APP / "main/kotlin").rglob("*.kt"), *(prepare.APP / "sideload/kotlin").rglob("*.kt")]):
        t = p.read_text()
        for m in re.finditer(r"@HiltViewModel\s+(?:internal )?class (\w+)", t):
            vms.append(re.search(r"^package ([\w.]+)", t, re.M).group(1) + "." + m.group(1))
    (out / "Pages.kt").write_text("package arvio.test.pages\n\nimport kotlin.test.Test\n\n" + "".join(f"class {v.split('.')[-1]}Opens {{ @Test fun opens() = arvio.test.TestApp.open({v}::class) }}\n" for v in vms))
    tests += len(vms)
    print(f"tests: {tests} in {made} files; {skipped} not for iOS")


if __name__ == "__main__":
    main()
