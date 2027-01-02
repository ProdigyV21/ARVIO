"""A small reader for Kotlin sources: enough structure (classes, constructors, functions) to
generate what the Android build gets from reflection, Hilt and Retrofit."""
import re

IDENT = r"[A-Za-z_][A-Za-z0-9_]*"


def mask(src):
    """Same length as src, with comments and string contents blanked (newlines kept)."""
    out = list(src)
    n = len(src)
    i = 0
    stack = []  # ('code', depth) inside ${ }, strings are handled by recursion below

    def blank(a, b):
        for k in range(a, b):
            if out[k] != "\n":
                out[k] = " "

    def string(i):
        """i is at the opening quote; returns the index after the string."""
        raw = src.startswith('"""', i)
        q = 3 if raw else 1
        j = i + q
        start = j
        while j < n:
            if raw and src.startswith('"""', j):
                while j + 3 < n and src[j + 3] == '"':
                    j += 1
                blank(start, j)
                return j + 3
            c = src[j]
            if not raw and c == '"':
                blank(start, j)
                return j + 1
            if not raw and c == "\\":
                j += 2
                continue
            if c == "$" and j + 1 < n and src[j + 1] == "{":
                blank(start, j + 2)
                j = code(j + 2, True)
                start = j - 1
                continue
            j += 1
        blank(start, n)
        return n

    def code(i, inner):
        depth = 0
        while i < n:
            c = src[i]
            if c == '"':
                i = string(i)
                continue
            if c == "'":
                j = i + 1
                if j < n and src[j] == "\\":
                    j += 2
                    while j < n and src[j] != "'":
                        j += 1
                else:
                    j += 1
                    while j < n and src[j] != "'" and j < i + 4:
                        j += 1
                blank(i + 1, j)
                i = j + 1
                continue
            if src.startswith("//", i):
                j = src.find("\n", i)
                j = n if j < 0 else j
                blank(i, j)
                i = j
                continue
            if src.startswith("/*", i):
                d, j = 1, i + 2
                while j < n and d:
                    if src.startswith("/*", j):
                        d += 1; j += 2
                    elif src.startswith("*/", j):
                        d -= 1; j += 2
                    else:
                        j += 1
                blank(i, j)
                i = j
                continue
            if inner:
                if c == "{":
                    depth += 1
                elif c == "}":
                    if depth == 0:
                        return i + 1
                    depth -= 1
            i += 1
        return n

    code(0, False)
    return "".join(out)


PAIRS = {"(": ")", "{": "}", "[": "]"}


def match(m, i):
    """Index of the bracket that closes m[i]."""
    o, c, d = m[i], PAIRS[m[i]], 0
    for k in range(i, len(m)):
        if m[k] == o:
            d += 1
        elif m[k] == c:
            d -= 1
            if d == 0:
                return k
    return len(m) - 1


def match_angle(m, i):
    d = 0
    for k in range(i, len(m)):
        if m[k] == "<":
            d += 1
        elif m[k] == ">" and m[k - 1] != "-":
            d -= 1
            if d == 0:
                return k
    return len(m) - 1


def split_top(s, sep=","):
    """Split at top-level separators, minding (), {}, [] and <>."""
    out, d, a, last = [], 0, 0, 0
    for k, c in enumerate(s):
        if c in "({[":
            d += 1
        elif c in ")}]":
            d -= 1
        elif c == "<" and k and (s[k - 1].isalnum() or s[k - 1] == "_"):
            a += 1
        elif c == ">" and a and s[k - 1] != "-":
            a -= 1
        elif c == sep and d == 0 and a == 0:
            out.append((last, k))
            last = k + 1
    out.append((last, len(s)))
    return out


class Param:
    def __init__(self, name, type, default, prop, annotations, private):
        self.name, self.type, self.default, self.prop = name, type, default, prop
        self.annotations, self.private = annotations, private

    def ann(self, name):
        for a in self.annotations:
            if re.match(r"@(?:\w+:)?(?:[\w.]+\.)?" + name + r"\b", a):
                return a
        return None


ANN = re.compile(r"@(?:(?:file|get|set|field|param|property):)?[A-Za-z_][\w.]*")


def take_annotations(src, m, i):
    """Reads annotations starting at i; returns (list of texts, index after them)."""
    anns = []
    while True:
        while i < len(m) and m[i].isspace():
            i += 1
        g = ANN.match(m, i)
        if not g:
            return anns, i
        j = g.end()
        if j < len(m) and m[j] == "(":
            j = match(m, j) + 1
        anns.append(src[i:j])
        i = j


def parse_params(src, m, a, b):
    """Parameters between the parentheses at a and b (exclusive)."""
    out = []
    for s, e in split_top(m[a:b]):
        s += a
        e += a
        if not m[s:e].strip():
            continue
        anns, i = take_annotations(src, m, s)
        g = re.compile(r"((?:(?:private|internal|public|protected|override|vararg|crossinline|noinline|final|open)\s+)*)(?:(val|var)\s+)?(`[^`]+`|" + IDENT + r")\s*:\s*").match(m, i)
        if not g:
            continue
        # type until top-level '='
        ty_start = g.end()
        d = an = 0
        eq = e
        k = ty_start
        while k < e:
            c = m[k]
            if c in "({[":
                d += 1
            elif c in ")}]":
                d -= 1
            elif c == "<":
                an += 1
            elif c == ">" and m[k - 1] != "-":
                an -= 1
            elif c == "=" and d == 0 and an <= 0:
                eq = k
                break
            k += 1
        ty = re.sub(r"\s+", " ", m[ty_start:eq].strip())
        out.append(Param(g.group(3).strip("`"), ty, src[eq + 1:e].strip() if eq < e else None, g.group(2), anns, "private" in g.group(1)))
    return out


class Cls:
    def __init__(self):
        self.name = self.kind = ""
        self.mods = []
        self.tparams = []
        self.params = None
        self.ctor_anns = []
        self.ctor_private = False
        self.anns = []
        self.outer = None
        self.body = None  # (start, end) of { }
        self.start = self.name_at = 0
        self.supers = ""
        self.file = None

    @property
    def path(self):
        return (self.outer.path + "." if self.outer else "") + self.name

    @property
    def fqn(self):
        return (self.file.pkg + "." if self.file.pkg else "") + self.path

    def ann(self, name):
        for a in self.anns:
            if re.match(r"@(?:[\w.]+\.)?" + name + r"\b", a):
                return a
        return None


DECL = re.compile(r"(?<![\w.:])((?:(?:private|internal|public|protected|open|abstract|final|sealed|data|enum|inner|value|annotation|companion|fun|expect|actual|external)\s+)*)(class|interface|object)\b(?:\s+(" + IDENT + r"))?")


def anns_before(src, m, i):
    """Annotations written directly before i (looking back over whitespace)."""
    anns = []
    while True:
        j = i
        while j > 0 and m[j - 1].isspace():
            j -= 1
        k = j
        if k > 0 and m[k - 1] == ")":
            d = 0
            while k > 0:
                k -= 1
                if m[k] == ")":
                    d += 1
                elif m[k] == "(":
                    d -= 1
                    if d == 0:
                        break
        while k > 0 and (m[k - 1].isalnum() or m[k - 1] in "_.:"):
            k -= 1
        if k > 0 and m[k - 1] == "@":
            anns.insert(0, src[k - 1:j])
            i = k - 1
            continue
        return anns


class KtFile:
    def __init__(self, rel, src):
        self.rel, self.src = rel, src
        self.m = mask(src)
        g = re.search(r"^\s*package\s+([\w.]+)", self.m, re.M)
        self.pkg = g.group(1) if g else ""
        self.imports = {}
        self.star = []
        for g in re.finditer(r"^import\s+([\w`]+(?:\.[\w`]+)*)(\.\*)?(?:\s+as\s+(\w+))?", self.m, re.M):
            if g.group(2):
                self.star.append(g.group(1))
            else:
                self.imports[g.group(3) or g.group(1).split(".")[-1]] = g.group(1)
        self.classes = []
        self._parse()

    def _parse(self):
        m, src = self.m, self.src
        for g in DECL.finditer(m):
            if g.group(3) is None and g.group(2) != "object":
                continue
            # `Foo::class`, `object :` expressions
            if g.group(3) is None and "companion" not in g.group(1):
                continue
            c = Cls()
            c.file = self
            c.kind = g.group(2)
            c.mods = g.group(1).split()
            c.name = g.group(3) or "Companion"
            if c.name in ("Companion",) and "companion" not in c.mods and g.group(3) is None:
                continue
            c.start = g.start()
            c.name_at = g.start(3) if g.group(3) else g.end()
            c.anns = anns_before(src, m, g.start())
            i = g.end()
            while i < len(m) and m[i].isspace():
                i += 1
            if i < len(m) and m[i] == "<":
                j = match_angle(m, i)
                c.tparams = [re.sub(r"\b(?:in|out|reified)\s+", "", m[i + 1 + a:i + 1 + b]).split(":")[0].strip() for a, b in split_top(m[i + 1:j])]
                i = j + 1
            anns, i2 = take_annotations(src, m, i)
            k = re.compile(r"((?:(?:private|internal|protected|public)\s+)?)(constructor\s*)?\(").match(m, i2)
            if k and (k.group(2) or not anns):
                c.ctor_anns = anns
                c.ctor_private = "private" in k.group(1)
                p = k.end() - 1
                e = match(m, p)
                if c.kind == "class":
                    c.params = parse_params(src, m, p + 1, e)
                i = e + 1
            elif c.kind == "class":
                c.params = []
            # supertypes, then body
            j = i
            while j < len(m) and m[j].isspace():
                j += 1
            if j < len(m) and m[j] == ":":
                d = 0
                k = j + 1
                while k < len(m):
                    ch = m[k]
                    if ch == "(":
                        k = match(m, k)
                    elif ch == "{":
                        break
                    elif ch == "}" :
                        break
                    elif ch == "\n" and not re.match(r"\s*([,{.(]|by\b)", m[k:k + 200]) and m[j + 1:k].strip() and not m[j + 1:k].rstrip().endswith((",", "by", ":")):
                        break
                    k += 1
                c.supers = re.sub(r"\s+", " ", m[j + 1:k].strip())
                j = k
            if j < len(m) and m[j] == "{":
                c.body = (j, match(m, j))
            self.classes.append(c)
        for c in self.classes:
            best = None
            for o in self.classes:
                if o is not c and o.body and o.body[0] < c.start < o.body[1]:
                    if best is None or o.body[0] > best.body[0]:
                        best = o
            c.outer = best
        # classes declared inside functions can't be named from outside
        for c in self.classes:
            lo, hi = (c.outer.body if c.outer else (-1, len(m)))
            d = 0
            for ch in m[lo + 1:c.start]:
                if ch == "{":
                    d += 1
                elif ch == "}":
                    d -= 1
            c.local = d != 0 or (c.outer is not None and getattr(c.outer, "local", False))

    def functions(self, c):
        """Functions declared directly in class c: (annotations, name, params, return type, is suspend)."""
        m, src = self.m, self.src
        out = []
        if not c.body:
            return out
        for g in re.compile(r"(?<!\w)((?:(?:suspend|abstract|override|private|internal|open|public|inline)\s+)*)fun\s+(?:<[^>]*>\s*)?(" + IDENT + r")\s*\(").finditer(m, c.body[0], c.body[1]):
            inner = [o for o in self.classes if o.outer is c and o.body and o.body[0] < g.start() < o.body[1]]
            if inner:
                continue
            p = g.end() - 1
            e = match(m, p)
            r = re.compile(r"\s*:\s*").match(m, e + 1)
            ret = "Unit"
            if r:
                k, a = r.end(), 0
                while k < len(m):
                    ch = m[k]
                    if ch == "<":
                        a += 1
                    elif ch == ">" and m[k - 1] != "-":
                        a -= 1
                    elif a <= 0 and (ch in "={" or ch == "\n"):
                        break
                    k += 1
                ret = re.sub(r"\s+", " ", m[r.end():k].strip())
            out.append((anns_before(src, m, g.start()), g.group(2), parse_params(src, m, p + 1, e), ret, "suspend" in g.group(1).split()))
        return out
