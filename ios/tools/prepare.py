#!/usr/bin/env python3
"""Makes the Android app's sources ready to compile for iOS.

  prepare.py --out DIR

Reads ../app/src/{main,sideload}/kotlin, leaves out what tools/exclude.txt names, puts the files of
overrides/ in place of (or next to) the Android ones, and writes to DIR/kotlin. What the Android
build gets from reflection or annotation processors is generated here: Gson models, the Hilt graph,
Retrofit services, R and BuildConfig. Resources go to DIR/resources, ready for the app bundle.
"""
import argparse, fnmatch, hashlib, os, re, shutil, sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import kt, resources

HERE = Path(__file__).resolve().parent
IOS = HERE.parent
APP = IOS.parent / "app" / "src"
ROOTS = [APP / "main/kotlin", APP / "sideload/kotlin"]

BUILTIN = {n: "kotlin." + n for n in "String Int Long Boolean Float Double Any Unit Byte Short Char Number Throwable Array IntArray LongArray FloatArray ByteArray DoubleArray CharSequence".split()}
BUILTIN.update({n: "kotlin.collections." + n for n in "List Map Set Collection MutableList MutableMap MutableSet Iterable ArrayList HashMap LinkedHashMap HashSet LinkedHashSet".split()})


def transform(rel, s):
    """Textual changes that hold for every file."""
    s = re.sub(r"^import kotlin\.jvm\.\w+\n", "", s, flags=re.M)
    extra = []
    m = kt.mask(s)
    # These carry thread-bound values along with a coroutine, which Kotlin's own don't do on iOS.
    for n in ("Dispatchers", "withContext"):
        s = re.sub(rf"\bkotlinx\.coroutines\.{n}\b", f"arvio.compat.{n}", s)
        if "import kotlinx.coroutines.*\n" in s and re.search(rf"\b{n}\b", m):
            extra.append(f"arvio.compat.{n}")
    # Kotlin on iOS has a ThreadLocal of its own, and no names inside another name for Character.
    for n in ("ThreadLocal", "Character"):
        if re.search(rf"(?<![\w.]){n}\b", m) and not re.search(rf"^import [\w.]+\.{n}$", s, re.M):
            extra.append(f"java.lang.{n}")
    # Kotlin refuses these Java ways on iOS.
    s = replace_code(s, r"(?<![\w.])String(?=\()", "jString")
    s = replace_code(s, r"(?<=\.)setCharAt(?=\()", "jSetCharAt")
    s = re.sub(r"(fun removeEldestEntry\(\w+: )(?:\w+\.)*(?:Mutable)?(?:Map\.)?(?:Mutable)?Entry(<[^()]*>)\??\)", r"\1MutableMap.MutableEntry\2?)", s)
    s = s.replace("import android.view.ViewGroup.LayoutParams.MATCH_PARENT\n", "import android.view.ViewGroup.LayoutParams.Companion.MATCH_PARENT\n")
    # java.util.LinkedHashMap can be subclassed and can keep access order; Kotlin's own can't on iOS.
    if "LinkedHashMap" in m:
        s = replace_code(s, r"(?<![\w.])LinkedHashMap\b", "JLinkedHashMap")
        s = s.replace("import java.util.JLinkedHashMap", "import java.util.LinkedHashMap").replace("java.util.LinkedHashMap", "kotlin.JLinkedHashMap")
        s = re.sub(r"^import kotlin\.JLinkedHashMap\n", "", s, flags=re.M)
    # Parts in C++ that iOS doesn't have (Discord).
    s = re.sub(r"\bexternal (fun \w+\([^()]*\))[ \t]*\n", '\\1 { throw UnsatisfiedLinkError("not on iOS") }\n', s)
    # Android's own way with regular expressions instead of Kotlin's for iOS.
    for n in ("Regex", "toRegex", "matches", "contains", "replace", "replaceFirst", "split", "splitToSequence"):
        if re.search(rf"\b{n}\b" if n == "Regex" else rf"(?:\.|\b(?=matches|contains)){n}\b", m):
            extra.append(f"arvio.compat.text.{n}")
    if "@Synchronized" in s:
        s = synchronized_functions(s)
    s = replace_arrays(s)
    if ".nativeKeyEvent" in s:
        s = s.replace(".nativeKeyEvent", ".androidEvent")
        s = re.sub(r"^import androidx\.compose\.ui\.input\.key\.androidEvent\n", "", s, flags=re.M)
        extra.append("arvio.compat.ui.androidEvent")
    s = re.sub(r"^import kotlinx\.datetime\.(Clock|Instant)$", r"import kotlin.time.\1", s, flags=re.M)
    # Local classes that extend TypeToken to keep their type argument.
    s = re.sub(r"object\s*:\s*((?:com\.google\.gson\.reflect\.)?TypeToken)\s*<(.+?)>\s*\(\)\s*\{\s*\}\s*\.type", r"com.google.gson.reflect.typeTokenOf<\2>()", s)
    if extra:
        g = re.search(r"^import .*\n", s, re.M)
        lines = "".join(f"import {e}\n" for e in extra)
        if g:
            s = s[:g.start()] + lines + s[g.start():]
        else:
            g = re.search(r"^package .*\n", s, re.M)
            s = s[:g.end()] + "\n" + lines + s[g.end():]
    return s


def replace_arrays(s):
    """Array<X>::class.java: iOS knows no class of an array of something."""
    return re.sub(r"\bArray<([\w.]+)\??>::class\.java\b", r"java.lang.Class.arrayOf(\1::class)", s)


def patch(texts, report):
    """Applies tools/patches.py: exact replacements in single files. One that no longer fits stops the build."""
    import patches
    for rel, old, new in patches.PATCHES:
        if rel not in texts:
            sys.exit(f"patches.py: no file {rel}")
        if texts[rel].count(old) != 1:
            sys.exit(f"patches.py: found {texts[rel].count(old)} times in {rel}: {old[:80]}")
        texts[rel] = texts[rel].replace(old, new)
    for rel, start, end, new in patches.CUTS:
        s = texts.get(rel, "")
        i = s.find(start)
        j = -1 if i < 0 else len(s) if end == "\0" else s.find(end, i)
        if j < 0 or s.count(start) != 1:
            sys.exit(f"patches.py: cut does not fit in {rel}: {start[:60]} ... {end[:60]}")
        texts[rel] = s[:i] + new + s[j:]
    for rel, lines in patches.DROP_IMPORTS.items():
        for l in lines:
            if f"import {l}\n" not in texts.get(rel, ""):
                sys.exit(f"patches.py: no import {l} in {rel}")
            texts[rel] = texts[rel].replace(f"import {l}\n", "")
    report.append(f"patches: {len(patches.PATCHES)}")


def replace_code(s, pattern, repl):
    """re.sub, but only outside comments and strings."""
    m = kt.mask(s)
    out, last = [], 0
    for g in re.finditer(pattern, m):
        out.append(s[last:g.start()])
        out.append(repl)
        last = g.end()
    out.append(s[last:])
    return "".join(out)


def synchronized_functions(s):
    """@Synchronized fun f() {...}  ->  fun f() { synchronized(this) {...} }"""
    while True:
        m = kt.mask(s)
        g = re.search(r"@Synchronized\b", m)
        if not g:
            return s
        f = re.compile(r"\bfun\b[^(]*\(").search(m, g.end())
        acc = re.compile(r"\s*(?:\w+\s+)*(get|set)\s*\(").match(m, g.end())
        if acc:
            f = acc
        e = kt.match(m, f.end() - 1)
        k, a = e + 1, 0
        while True:
            c = m[k]
            if c == "<":
                a += 1
            elif c == ">" and m[k - 1] != "-":
                a -= 1
            elif a <= 0 and c in "={":
                break
            k += 1
        if m[k] == "{":
            z = kt.match(m, k)
            s = s[:k + 1] + " synchronized(this) {" + s[k + 1:z] + "} }" + s[z + 1:]
        else:
            # the expression ends where its brackets are closed and the next line starts a declaration
            d, z = 0, k + 1
            while z < len(m):
                c = m[z]
                if c in "({[":
                    d += 1
                elif c in ")}]":
                    if d == 0:
                        break
                    d -= 1
                elif c == "\n" and d == 0 and m[k + 1:z].strip():
                    nxt = m[z:z + 400].lstrip()
                    if not re.match(r"(\.|\?\.|\?:|&&|\|\||\+|-|\*|else\b|as\b|in\b)", nxt) and not m[k + 1:z].rstrip().endswith(("&&", "||", "+", "=", "?:", ",", "else")):
                        break
                z += 1
            s = s[:k + 1] + " synchronized(this) {" + s[k + 1:z] + " }" + s[z:]
        s = s[:g.start()] + s[g.end():]


class Project:
    def __init__(self, files):
        self.files = files
        self.by_fqn = {}
        for f in files:
            for c in f.classes:
                if not c.local:
                    self.by_fqn.setdefault(c.fqn, c)

    def resolve(self, name, file, cls=None):
        """Full name of a (possibly dotted) type name used in file, inside class cls."""
        head, _, rest = name.partition(".")
        if head[:1].islower() and rest:
            return name
        tail = "." + rest if rest else ""
        o = cls
        while o is not None:
            if o.name == head:
                return o.fqn + tail
            if o.fqn + "." + head in self.by_fqn:
                return o.fqn + "." + head + tail
            o = o.outer
        if head in file.imports:
            return file.imports[head] + tail
        if (file.pkg + "." + head) in self.by_fqn:
            return file.pkg + "." + head + tail
        for p in file.star:
            if p + "." + head in self.by_fqn:
                return p + "." + head + tail
        return BUILTIN.get(head, head) + tail

    def canon(self, ty, file, cls=None):
        """Canonical text of a type, used as the key in the dependency graph."""
        ty = re.sub(r"@[\w.]+(\([^)]*\))?\s*", "", ty).strip().rstrip("?").strip()
        if "->" in ty:
            return ty
        g = re.match(r"([\w.]+)\s*(?:<(.*)>)?$", ty, re.S)
        if not g:
            return ty
        base = self.resolve(g.group(1), file, cls)
        if g.group(2):
            args = g.group(2)
            return base + "<" + ", ".join(self.canon(args[a:b], file, cls) for a, b in kt.split_top(args)) + ">"
        return base


def write(out, rel, text):
    p = out / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(text)


# ---------------------------------------------------------------- Gson models

GSON_SEED = re.compile(r"\b(Gson|gson|retrofit2|TypeToken|moshi|Moshi|JsonParser|fromJson)\b")


# They look like models for JSON, but never are one.
NO_MODEL = {"SharedSearches", "StalkerChannelListLoader", "ReleaseCalendarRepository.TitleRead", "ReleaseCalendarRepository.TimeServiceHealth"}


def gson_models(pr, report):
    """Adds to each file a function that registers its JSON models."""
    wanted, queue = set(), []

    def want(c):
        if c and c.path in NO_MODEL:
            return
        if c and c.fqn not in wanted and not c.local and c.kind == "class" and "annotation" not in c.mods and "sealed" not in c.mods and "abstract" not in c.mods and "inner" not in c.mods:
            if "enum" in c.mods or (c.params and not c.ctor_private and all(p.prop for p in c.params)):
                wanted.add(c.fqn)
                queue.append(c)

    for f in pr.files:
        if GSON_SEED.search(f.m) or f.pkg in ("com.arflix.tv.data.model", "com.arflix.tv.data.api"):
            for g in re.finditer(r"\b(?:[A-Z]\w*\.)*[A-Z]\w*\b", f.m):
                fqn = pr.resolve(g.group(0), f)
                want(pr.by_fqn.get(fqn))
            for c in f.classes:
                want(c)
    while queue:
        c = queue.pop()
        for p in c.params or []:
            for g in re.finditer(r"[\w.]*\b[A-Z]\w*", p.type):
                want(pr.by_fqn.get(pr.resolve(g.group(0), c.file, c)))

    per_file = {}
    for fqn in wanted:
        c = pr.by_fqn[fqn]
        per_file.setdefault(c.file.rel, []).append(c)

    def local_name(c, name):
        """name as it must be written at the end of the file (nested names qualified)."""
        head = name.split(".")[0]
        o = c
        while o is not None:
            if o.fqn + "." + head in pr.by_fqn:
                return o.path + "." + name
            if o.name == head and o.outer:
                return o.path + name[len(head):]
            o = o.outer
        return name

    def type_expr(c, t):
        t = re.sub(r"@[\w.]+(\([^)]*\))?\s*", "", t).strip()
        while t.startswith("(") and t.endswith(")") and "->" not in t:
            t = t[1:-1].strip()
        if "->" in t or t == "*":
            return "jt(Any::class)"
        t = t.rstrip("?").strip()
        t = re.sub(r"^(out|in)\s+", "", t)
        g = re.match(r"([\w.]+)\s*(?:<(.*)>)?$", t, re.S)
        if not g:
            return "jt(Any::class)"
        if g.group(1) in c.tparams:
            return f"jv({c.tparams.index(g.group(1))})"
        n = local_name(c, g.group(1))
        if g.group(2):
            a = g.group(2)
            args = ", ".join(("jn(" + type_expr(c, a[x:y]) + ")" if a[x:y].strip().endswith("?") else type_expr(c, a[x:y])) for x, y in kt.split_top(a))
            if n == "Array":
                return "jt(Any::class)"
            return f"jp({n}::class, {args})"
        return f"jt({n}::class)"

    names = []
    total = 0
    relax = {}
    for rel, classes in sorted(per_file.items()):
        f = classes[0].file
        fn = "gsonModels_" + hashlib.md5(rel.encode()).hexdigest()[:8]
        lines = [f"\n\n// Generated by ios/tools/prepare.py: what Gson reads through reflection on Android.",
                 f"internal fun {fn}(r: arvio.compat.gson.ModelRegistry) {{", "    with(r) {"]
        for c in sorted(classes, key=lambda c: c.start):
            total += 1
            o = c
            while o is not None:
                if o.outer is not None and ("private" in o.mods or "protected" in o.mods):
                    relax.setdefault(rel, set()).add(o.start)
                o = o.outer
            if "enum" in c.mods:
                body = f.src[c.body[0] + 1:c.body[1]] if c.body else ""
                bm = f.m[c.body[0] + 1:c.body[1]] if c.body else ""
                ren = []
                for g in re.finditer(r"@(?:[\w.]+\.)?SerializedName\b", bm):
                    p = bm.index("(", g.end())
                    e = kt.match(bm, p)
                    vals = re.findall(r'"([^"]*)"', body[p:e])
                    k = re.compile(r"(?:\s|@[\w.]+(?:\([^)]*\))?)*(\w+)").match(bm, e + 1)
                    ren += [f'"{k.group(1)}" to "{v}"' for v in vals]
                lines.append(f"        enum({c.path}::class, {c.path}.entries{''.join(', ' + r for r in ren)})")
                continue
            ps = c.params
            tp = "<" + ", ".join("Any?" for _ in c.tparams) + ">" if c.tparams else ""
            fields = []
            for p in ps:
                sn = p.ann("SerializedName")
                name = f'"{p.name}"'
                if sn:
                    vals = re.findall(r'"([^"]*)"', sn)
                    name = ", ".join(f'"{v}"' for v in vals)
                ad = p.ann("JsonAdapter")
                adx = ""
                if ad:
                    k = re.search(r"\(\s*([\w.]+)::class", ad).group(1)
                    adx = f", adapter = {{ {local_name(c, k)}() }}"
                fl = ""
                if p.type.endswith("?"):
                    fl = ", nullable = true"
                if p.ann("Transient"):
                    fl += ", skip = true"
                fields.append(f"jf({name}, type = {type_expr(c, p.type)}{fl}{adx})")
            noarg = "null"
            if all(p.default is not None for p in ps):
                noarg = f"{{ {c.path}{tp}() }}"
            getters = ", ".join(("null" if p.private else f"o.{p.name}") for p in ps)
            lines.append(f"        add({c.path}::class, listOf({', '.join(fields)}),")
            lines.append(f"            {noarg}, {{ a -> {c.path}{tp}({', '.join(f'{p.name} = a({i})' for i, p in enumerate(ps))}) }}) {{ o -> o as {c.path}{'<' + ', '.join('*' for _ in c.tparams) + '>' if c.tparams else ''}; arrayOf<Any?>({getters}) }}")
        lines += ["    }", "}"]
        names.append((f.pkg, fn))
        f.append = getattr(f, "append", "") + "\n".join(lines) + "\n"
    for rel, starts in relax.items():
        f = next(x for x in pr.files if x.rel == rel)
        for st in sorted(starts, reverse=True):
            seg = f.src[st:st + 200]
            f.src = f.src[:st] + re.sub(r"\b(private|protected)\b", "internal", seg, count=1) + f.src[st + 200:]
    report.append(f"gson models: {total}")
    return "package com.arflix.tv.generated\n\nfun registerGsonModels(r: arvio.compat.gson.ModelRegistry) {\n" + "".join(
        f"    {p}.{n}(r)\n" for p, n in names) + "}\n"


# ---------------------------------------------------------------- Retrofit

def retrofit_services(pr, report):
    out = ["package com.arflix.tv.generated\n", "import arvio.compat.retrofit.ServiceCall\n", "fun registerRetrofitServices() {"]
    impl = []
    n = 0
    for f in pr.files:
        if "retrofit2.http" not in f.m:
            continue
        for c in f.classes:
            if c.kind != "interface" or not c.body:
                continue
            fns = f.functions(c)
            http = re.compile(r"@(?:retrofit2\.http\.)?(GET|POST|PUT|PATCH|DELETE|HEAD|HTTP)\b(.*)", re.S)
            if not any(http.match(a) for x in fns for a in x[0]):
                continue
            n += 1
            cn = c.path.replace(".", "_") + "_Service"
            out.append(f"    retrofit2.registerService({c.fqn}::class) {{ {cn}(it) }}")
            impl.append(f"private class {cn}(private val retrofit: retrofit2.Retrofit) : {c.fqn} {{")
            for anns, name, params, ret, susp in fns:
                h = next((http.match(a) for a in anns if http.match(a)), None)
                if not h:
                    continue
                verb, rest = h.group(1), h.group(2)
                path = re.search(r'"([^"]*)"', rest if verb != "HTTP" else re.search(r"path\s*=\s*(.*)", rest, re.S).group(1))
                path = f'"{path.group(1)}"' if path else '""'
                # @POST(Constants.ADDRESS + "way"): the address comes from the app's own constant.
                lead = re.match(r'\(\s*([A-Z]\w*)((?:\.\w+)+)\s*\+\s*$', rest.split('"')[0])
                if lead:
                    path = f"{pr.resolve(lead.group(1), f, c)}{lead.group(2)} + {path}"
                if verb == "HTTP":
                    verb = re.search(r'method\s*=\s*"(\w+)"', rest).group(1)

                def ty(t):
                    q = "?" if t.strip().endswith("?") else ""
                    t2 = re.sub(r"@[\w.]+\s*", "", t).strip().rstrip("?")
                    g = re.match(r"([\w.]+)\s*(?:<(.*)>)?$", t2, re.S)
                    b = pr.resolve(g.group(1), f, c)
                    a = ""
                    if g.group(2):
                        a = "<" + ", ".join(ty(g.group(2)[x:y]) for x, y in kt.split_top(g.group(2))) + ">"
                    return b + a + q
                sig = ", ".join(f"{p.name}: {ty(p.type)}" for p in params)
                impl.append(f"    override {'suspend ' if susp else ''}fun {name}({sig}): {ty(ret)} {{")
                impl.append(f'        val call = ServiceCall(retrofit, "{verb}", {path})')
                for a in anns:
                    if re.match(r"@(?:[\w.]+\.)?Headers\b", a):
                        for v in re.findall(r'"([^"]*)"', a):
                            impl.append(f'        call.header("{v.split(":", 1)[0].strip()}", "{v.split(":", 1)[1].strip()}")')
                for p in params:
                    for a in p.annotations:
                        g = re.match(r"@(?:[\w.]+\.)?(\w+)\s*(?:\((.*)\))?$", a, re.S)
                        kind, arg = g.group(1), g.group(2) or ""
                        v = re.search(r'"([^"]*)"', arg)
                        v = v.group(1) if v else ""
                        enc = "true" if re.search(r"encoded\s*=\s*true", arg) else "false"
                        code = {
                            "Path": f'call.path("{v}", {p.name}, {enc})', "Query": f'call.query("{v}", {p.name}, {enc})',
                            "Header": f'call.header("{v}", {p.name})', "Field": f'call.field("{v}", {p.name})',
                            "QueryMap": f"call.queryMap({p.name})", "Url": f"call.url({p.name})",
                            "Body": f"call.body({p.name})", "HeaderMap": f"call.headerMap({p.name})", "Tag": f"call.tag({p.name})",
                        }.get(kind)
                        if code:
                            impl.append("        " + code)
                        else:
                            report.append(f"retrofit: {c.fqn}.{name}: @{kind} not handled")
                impl.append(f"        return call.{'await' if susp else 'call'}()")
                impl.append("    }")
            impl.append("}\n")
    out.append("}\n")
    report.append(f"retrofit services: {n}")
    return "\n".join(out + impl)


# ---------------------------------------------------------------- Hilt

def hilt_graph(pr, report):
    prov = {}      # key -> expression builder
    single = {}
    missing = []

    def qual(anns):
        for a in anns:
            g = re.match(r'@(?:[\w.]+\.)?Named\(\s*(?:value\s*=\s*)?"([^"]*)"', a)
            if g:
                return "@" + g.group(1)
        return ""

    def key(ty, f, c, anns):
        return pr.canon(ty, f, c) + qual(anns)

    ctor, modules, vms, eps, workers, fieldinj = {}, [], [], [], [], []
    for f in pr.files:
        for c in f.classes:
            if c.local:
                continue
            second = re.compile(r"@(?:javax\.inject\.)?Inject\s*(?:internal\s+)?constructor\s*\(").search(f.m, c.body[0], c.body[1]) if c.body else None
            if second and not any(o.outer is c and o.body and o.body[0] < second.start() < o.body[1] for o in f.classes):
                c.params = kt.parse_params(f.src, f.m, second.end(), kt.match(f.m, second.end() - 1))
                c.ctor_anns = c.ctor_anns + ["@Inject"]
            if any(re.match(r"@(?:javax\.inject\.)?Inject\b", a) for a in c.ctor_anns) and not c.ann("HiltViewModel"):
                ctor[c.fqn] = c
            if c.ann("HiltViewModel"):
                vms.append(c)
            if c.ann("Module") and "Worker" not in c.name:
                modules.append(c)
            if c.ann("EntryPoint"):
                eps.append(c)
            if c.ann("HiltWorker"):
                workers.append(c)
            if c.body and re.search(r"@(?:javax\.inject\.)?Inject\s+(?:\w+\s+)*lateinit\s+var", f.m[c.body[0]:c.body[1]]):
                fieldinj.append(c)

    order, lines = [], []
    done = {}

    def fn_name(k):
        return "g_" + re.sub(r"\W+", "_", k.replace("com.arflix.tv.", ""))

    def dep(ty, f, c, anns, who):
        nullable = ty.strip().endswith("?")
        ca = pr.canon(ty, f, c)
        if any("ApplicationContext" in a or "ActivityContext" in a for a in anns) or ca in ("android.content.Context", "android.app.Application"):
            return "app"
        g = re.match(r"(javax\.inject\.Provider|dagger\.Lazy)<(.*)>$", ca, re.S)
        if g:
            inner = need(g.group(2) + qual(anns), who)
            if g.group(1).endswith("Provider"):
                return f"javax.inject.Provider {{ {inner} }}"
            return f"dagger.LazyOf {{ {inner} }}"
        return need(ca + qual(anns), who)

    provides = {}
    for c in modules:
        for anns, name, params, ret, _ in c.file.functions(c):
            if any(re.search(r"\bProvides\b", a) for a in anns):
                provides[key(ret, c.file, c, anns)] = ("p", c, name, params, anns)
            elif any(re.search(r"\bBinds\b", a) for a in anns):
                provides[key(ret, c.file, c, anns)] = ("b", c, name, params, anns)

    def need(k, who):
        if k in done:
            return fn_name(k) + "()"
        done[k] = True
        fqn = k.split("@")[0].split("<")[0]
        if k in provides:
            kind, c, name, params, anns = provides[k]
            args = ", ".join(dep(p.type, c.file, c, p.annotations, k) for p in params)
            expr = args if kind == "b" else f"{c.fqn}.{name}({args})"
            single_ = any("Singleton" in a for a in anns)
        elif fqn in ctor:
            c = ctor[fqn]
            args = ", ".join(f"{p.name} = " + dep(p.type, c.file, c, p.annotations, k) for p in c.params if not (p.default and False))
            expr = f"{c.fqn}({args})"
            single_ = c.ann("Singleton") is not None
        else:
            missing.append(f"{k}  (needed by {who})")
            expr, single_ = f'error("not provided: {k}")', False
        ty = re.sub(r"@.*", "", k)
        if single_:
            lines.append(f"    private val s_{fn_name(k)} = lazy {{ {expr} }}\n    internal fun {fn_name(k)}(): {ty} = s_{fn_name(k)}.value")
        else:
            lines.append(f"    internal fun {fn_name(k)}(): {ty} = {expr}")
        return fn_name(k) + "()"

    vm = []
    for c in vms:
        args = []
        for p in c.params:
            if pr.canon(p.type, c.file, c).endswith("SavedStateHandle"):
                args.append(f"{p.name} = handle")
            else:
                args.append(f"{p.name} = " + dep(p.type, c.file, c, p.annotations, c.fqn))
        vm.append(f"            {c.fqn}::class -> {c.fqn}({', '.join(args)})")
    ep = []
    for c in eps:
        b = [f"    private object {c.path.replace('.', '_')}_Impl : {c.fqn} {{"]
        for anns, name, params, ret, _ in c.file.functions(c):
            r = pr.canon(ret, c.file, c)
            b.append(f"        override fun {name}(): {r} = {dep(ret, c.file, c, anns, c.fqn)}")
        b.append("    }")
        lines.append("\n".join(b))
        ep.append(f"            {c.fqn}::class -> {c.path.replace('.', '_')}_Impl")
    wk = []
    for c in workers:
        args = []
        for p in c.params:
            ca = pr.canon(p.type, c.file, c)
            if p.ann("Assisted"):
                args.append(f"{p.name} = " + ("app" if ca.endswith("Context") else "params"))
            else:
                args.append(f"{p.name} = " + dep(p.type, c.file, c, p.annotations, c.fqn))
        wk.append(f"            {c.fqn}::class -> {c.fqn}({', '.join(args)})")
    inj = []
    for c in fieldinj:
        b = [f"    fun inject(x: {c.fqn}) {{"]
        seg = (c.body[0], c.body[1])
        for g in re.compile(r"@(?:javax\.inject\.)?Inject\s+(?:\w+\s+)*lateinit\s+var\s+(\w+)\s*:\s*([^\n=]+)").finditer(c.file.m, *seg):
            if pr.canon(g.group(2), c.file, c).endswith("HiltWorkerFactory"):
                continue
            b.append(f"        x.{g.group(1)} = {dep(g.group(2), c.file, c, [], c.fqn)}")
        b.append("    }")
        inj.append("\n".join(b))
    report.append(f"hilt: {len(vms)} view models, {len(eps)} entry points, {len(done)} bindings, {len(workers)} workers")
    for x in missing:
        report.append("hilt: not provided: " + x)
    return ("package com.arflix.tv.generated\n\nimport arvio.compat.di.DiGraph\n\n"
            "/** What Hilt generates on Android. */\nobject HiltGraph : DiGraph {\n    lateinit var app: android.app.Application\n\n"
            + "\n".join(lines) + "\n\n"
            + "    override fun viewModel(type: kotlin.reflect.KClass<*>, handle: androidx.lifecycle.SavedStateHandle): androidx.lifecycle.ViewModel? =\n        when (type) {\n"
            + "\n".join(vm) + "\n            else -> null\n        }\n\n"
            + "    override fun entryPoint(type: kotlin.reflect.KClass<*>): Any? =\n        when (type) {\n" + "\n".join(ep) + "\n            else -> null\n        }\n\n"
            + "    override fun worker(type: kotlin.reflect.KClass<*>, params: androidx.work.WorkerParameters): androidx.work.ListenableWorker? =\n        when (type) {\n" + "\n".join(wk) + "\n            else -> null\n        }\n\n"
            + "\n".join(inj) + "\n}\n")


# ---------------------------------------------------------------- BuildConfig

def build_config():
    gradle = (IOS.parent / "app/build.gradle.kts").read_text()
    sec = {}
    for name in ("secrets.defaults.properties", "secrets.properties"):
        p = IOS.parent / name
        if p.exists():
            for line in p.read_text().splitlines():
                if "=" in line and not line.startswith("#"):
                    k, v = line.split("=", 1)
                    if v.strip():
                        sec[k.strip()] = v.strip()
    for k in list(sec) + ["SPORTS_METADATA_URL"]:
        if os.environ.get(k):
            sec[k] = os.environ[k]
    sec = {k: ("" if v.startswith("your-") else v) for k, v in sec.items()}
    version = re.search(r'versionName\s*=\s*"([^"]+)"', gradle).group(1)
    code = re.search(r"versionCode\s*=\s*(\d+)", gradle).group(1)
    sec.setdefault("DISCORD_APPLICATION_ID", sec.get("DISCORD_CLIENT_ID", ""))
    strings = ("APP_ANON_KEY DISCORD_APPLICATION_ID GOOGLE_WEB_CLIENT_ID MDBLIST_CLIENT_ID NETLIFY_BACKEND_URL PREMIUM_AI_URL SIMKL_CLIENT_ID "
               "SIMKL_V2_CLIENT_ID SPORTS_METADATA_URL SUPABASE_ANON_KEY SUPABASE_URL TELEGRAM_API_HASH TELEGRAM_API_ID TMDB_API_KEY TRAKT_CLIENT_ID TRAKT_CLIENT_SECRET").split()
    debug = "true" if os.environ.get("ARVIO_IOS_DEBUG") == "1" else "false"
    flags = dict(AUDIO_SYNC_AVAILABLE="true", DEBUG=debug, DISCORD_RICH_PRESENCE_AVAILABLE="false", ENABLE_CRASH_REPORTING="false",
                 ENABLE_NETLIFY_CLOUD_SYNC="true", ENABLE_REALTIME_CLOUD_SYNC="true", ENABLE_REALTIME_WATCH_SYNC="false", ENABLE_PERIODIC_CLOUD_PULL="false",
                 ENABLE_SUPABASE_SYNC_MIRROR="false", ENABLE_TMDB_EDGE_PROXY="false", ENABLE_TRAKT_EDGE_PROXY="false", FEATURE_PLUGINS_ENABLED="true",
                 OFFLINE_DOWNLOADS_AVAILABLE="true", PARTNER_MANAGEMENT_ENABLED="true" if os.environ.get("ARVIO_PARTNER") == "1" else "false", RECORDING_FOREGROUND_SERVICE="false", SELF_UPDATE_ENABLED="true", YOUTUBE_SEARCH_AVAILABLE="true")
    esc = lambda v: v.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$")
    return ("package com.arflix.tv\n\nobject BuildConfig {\n"
            f'    const val VERSION_NAME = "{version}"\n    const val VERSION_CODE = {code}\n'
            '    const val APPLICATION_ID = "com.arvio.tv"\n    const val BUILD_TYPE = "release"\n    const val FLAVOR = "sideload"\n'
            '    const val GITHUB_OWNER = "ProdigyV21"\n    const val GITHUB_REPO = "ARVIO"\n'
            + "".join(f'    const val {k} = "{esc(sec.get(k, ""))}"\n' for k in strings)
            + "".join(f"    const val {k} = {v}\n" for k, v in flags.items()) + "}\n")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    args = ap.parse_args()
    out = Path(args.out)
    shutil.rmtree(out, ignore_errors=True)
    report = []
    exclude = [l.split("#")[0].strip() for l in (HERE / "exclude.txt").read_text().splitlines()]
    exclude = [e for e in exclude if e]
    used = set()
    texts = {}
    for root in ROOTS:
        for p in sorted(root.rglob("*.kt")):
            rel = p.relative_to(root).as_posix()
            hit = [e for e in exclude if fnmatch.fnmatch(rel, e)]
            if hit:
                used.update(hit)
                continue
            texts[rel] = p.read_text()
    for e in exclude:
        if e not in used:
            report.append(f"exclude.txt: nothing matches {e}")
    for p in sorted((IOS / "overrides").rglob("*.kt")):
        texts[p.relative_to(IOS / "overrides").as_posix()] = p.read_text()
    patch(texts, report)
    files = [kt.KtFile(rel, transform(rel, s)) for rel, s in texts.items()]
    pr = Project(files)
    k = out / "kotlin"
    write(k, "com/arflix/tv/generated/GsonModels.kt", gson_models(pr, report))
    write(k, "com/arflix/tv/generated/RetrofitServices.kt", retrofit_services(pr, report))
    write(k, "com/arflix/tv/generated/HiltGraph.kt", hilt_graph(pr, report))
    write(k, "com/arflix/tv/BuildConfig.kt", build_config())
    resources.generate([APP / "main/res", APP / "main/res-player", APP / "sideload/res"], APP / "main/assets", out / "resources/android", k, report)
    # What Android packs as Java resources (ArvioCollections).
    for p in sorted((IOS.parent / "web/lib/shared").glob("*")):
        if p.is_file():
            t = out / "resources/android/java" / p.name
            t.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(p, t)
    for f in files:
        write(k, f.rel, f.src + getattr(f, "append", ""))
    report.append(f"files: {len(files)}")
    (out / "report.txt").write_text("\n".join(report) + "\n")
    print("\n".join(report))


if __name__ == "__main__":
    main()
