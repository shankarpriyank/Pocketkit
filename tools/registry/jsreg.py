"""A tiny reader for the tool registry chunk of the local Jellykit copy.

The registry (readable/chunks/1df2bk56bfhqj.js) is a Turbopack chunk: a list of modules, each a
function that builds arrays of tool objects, sometimes through small factory helpers such as
`er("camel-case", "camelCase", ...)`. This module parses just enough JavaScript to evaluate those
arrays: object and array literals, strings, template literals, numbers, `!0`/`!1`, spreads, member
access, calls to the factory helpers and the two string methods they use. Everything else
(icons, React components) becomes an opaque `Ref`.
"""
import re

# ---------------------------------------------------------------------------------------------
# Tokenizer

PUNCT = ["...", "=>", "{", "}", "[", "]", "(", ")", ",", ":", ".", "!", "=", ";", "?", "-", "+", "*", "/", "<", ">", "&", "|"]
ID_RE = re.compile(r"[A-Za-z_$][A-Za-z0-9_$]*")
NUM_RE = re.compile(r"(?:0[xX][0-9a-fA-F]+|(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?)")
ESCAPES = {"n": "\n", "t": "\t", "r": "\r", "b": "\b", "f": "\f", "v": "\v", "0": "\0"}


class Tok:
    __slots__ = ("kind", "value", "pos")

    def __init__(self, kind, value, pos):
        self.kind, self.value, self.pos = kind, value, pos

    def __repr__(self):
        return f"Tok({self.kind},{self.value!r}@{self.pos})"


def read_string(src, i, quote):
    """Reads a '...' or "..." string starting at the quote; returns (value, next index)."""
    out = []
    i += 1
    while True:
        c = src[i]
        if c == quote:
            return "".join(out), i + 1
        if c == "\\":
            n = src[i + 1]
            if n == "u":
                if src[i + 2] == "{":
                    j = src.index("}", i)
                    out.append(chr(int(src[i + 3:j], 16)))
                    i = j + 1
                else:
                    out.append(chr(int(src[i + 2:i + 6], 16)))
                    i += 6
                continue
            if n == "x":
                out.append(chr(int(src[i + 2:i + 4], 16)))
                i += 4
                continue
            if n == "\n":
                i += 2
                continue
            out.append(ESCAPES.get(n, n))
            i += 2
            continue
        out.append(c)
        i += 1


def tokenize(src, start=0, end=None):
    end = len(src) if end is None else end
    toks = []
    i = start
    while i < end:
        c = src[i]
        if c in " \t\r\n":
            i += 1
            continue
        if src.startswith("//", i):
            i = src.index("\n", i)
            continue
        if src.startswith("/*", i):
            i = src.index("*/", i) + 2
            continue
        if c in "\"'":
            v, i2 = read_string(src, i, c)
            toks.append(Tok("str", v, i))
            i = i2
            continue
        if c == "`":
            # Template literal: a list of string parts and ("expr", source) parts.
            parts, buf, j = [], [], i + 1
            while src[j] != "`":
                if src[j] == "\\":
                    n = src[j + 1]
                    buf.append(ESCAPES.get(n, n))
                    j += 2
                elif src.startswith("${", j):
                    depth, k = 1, j + 2
                    while depth:
                        if src[k] == "{":
                            depth += 1
                        elif src[k] == "}":
                            depth -= 1
                        elif src[k] in "\"'":
                            _, k = read_string(src, k, src[k])
                            continue
                        k += 1
                    parts.append("".join(buf))
                    buf = []
                    parts.append(("expr", src[j + 2:k - 1]))
                    j = k
                else:
                    buf.append(src[j])
                    j += 1
            parts.append("".join(buf))
            toks.append(Tok("tpl", parts, i))
            i = j + 1
            continue
        m = NUM_RE.match(src, i)
        if m and (c.isdigit() or (c == "." and src[i + 1:i + 2].isdigit())):
            t = m.group(0)
            v = int(t, 16) if t[:2].lower() == "0x" else (float(t) if any(x in t for x in ".eE") else int(t))
            toks.append(Tok("num", v, i))
            i = m.end()
            continue
        m = ID_RE.match(src, i)
        if m:
            toks.append(Tok("id", m.group(0), i))
            i = m.end()
            continue
        for p in PUNCT:
            if src.startswith(p, i):
                toks.append(Tok("p", p, i))
                i += len(p)
                break
        else:
            raise SyntaxError(f"unexpected character {c!r} at {i}")
    toks.append(Tok("eof", None, end))
    return toks


# ---------------------------------------------------------------------------------------------
# Values

class Ref:
    """Anything we don't evaluate (icons, components, imports)."""

    def __init__(self, name):
        self.name = name

    def __repr__(self):
        return f"Ref({self.name})"


class Func:
    def __init__(self, name, params, body, env):
        self.name, self.params, self.body, self.env = name, params, body, env


# ---------------------------------------------------------------------------------------------
# Parser producing a small AST of tuples, evaluated later against an environment.

class Parser:
    def __init__(self, toks):
        self.t = toks
        self.i = 0

    def peek(self, k=0):
        return self.t[self.i + k]

    def next(self):
        tok = self.t[self.i]
        self.i += 1
        return tok

    def accept(self, value):
        tok = self.peek()
        if tok.kind in ("p", "id") and tok.value == value:
            self.i += 1
            return True
        return False

    def expect(self, value):
        tok = self.next()
        if tok.value != value:
            raise SyntaxError(f"expected {value!r}, got {tok}")
        return tok

    # expression := unary (binary-op unary)* [? expression : expression]
    # (no precedence between binary operators; the registry only uses them in trivial places)
    def expr(self):
        left = self.unary()
        while self.peek().kind == "p" and self.peek().value in ("+", "/", "*", "-"):
            op = self.next().value
            right = self.unary()
            left = ("bin", op, left, right)
        if self.peek().kind == "p" and self.peek().value == "?":
            self.next()
            a = self.expr()
            self.expect(":")
            b = self.expr()
            left = ("cond", left, a, b)
        return left

    def unary(self):
        tok = self.peek()
        if tok.kind == "p" and tok.value == "!":
            self.next()
            return ("not", self.unary())
        if tok.kind == "p" and tok.value == "-":
            self.next()
            return ("neg", self.unary())
        if tok.kind == "id" and tok.value == "void":
            self.next()
            self.unary()
            return ("lit", None)
        return self.postfix(self.primary())

    def postfix(self, node):
        while True:
            tok = self.peek()
            if tok.kind == "p" and tok.value == ".":
                self.next()
                name = self.next()
                node = ("member", node, name.value)
            elif tok.kind == "p" and tok.value == "(":
                self.next()
                args = self.list_items(")")
                node = ("call", node, args)
            else:
                return node

    def list_items(self, close):
        items = []
        while not self.accept(close):
            if self.accept("..."):
                items.append(("spread", self.expr()))
            else:
                items.append(self.expr())
            if not self.accept(","):
                self.expect(close)
                break
        return items

    def primary(self):
        tok = self.next()
        if tok.kind == "str":
            return ("lit", tok.value)
        if tok.kind == "num":
            return ("lit", tok.value)
        if tok.kind == "tpl":
            parts = []
            for p in tok.value:
                if isinstance(p, tuple):
                    parts.append(Parser(tokenize(p[1])).expr())
                else:
                    parts.append(("lit", p))
            return ("tpl", parts)
        if tok.kind == "id":
            if tok.value == "true":
                return ("lit", True)
            if tok.value == "false":
                return ("lit", False)
            if tok.value == "null":
                return ("lit", None)
            if tok.value == "new":
                self.postfix(self.primary())
                return ("opaque", "new")
            return ("id", tok.value)
        if tok.kind == "p" and tok.value == "[":
            return ("array", self.list_items("]"))
        if tok.kind == "p" and tok.value == "{":
            props = []
            while not self.accept("}"):
                if self.accept("..."):
                    props.append(("spread", self.expr()))
                else:
                    k = self.next()
                    key = k.value
                    if self.accept(":"):
                        props.append((key, self.expr()))
                    else:  # shorthand {a}
                        props.append((key, ("id", key)))
                if not self.accept(","):
                    self.expect("}")
                    break
            return ("object", props)
        if tok.kind == "p" and tok.value == "(":
            e = self.expr()
            while self.accept(","):  # comma expression: value is the last one
                e = self.expr()
            self.expect(")")
            return e
        raise SyntaxError(f"unexpected token {tok}")


def evaluate(node, env):
    kind = node[0]
    if kind == "lit":
        return node[1]
    if kind == "not":
        v = evaluate(node[1], env)
        return not v if not isinstance(v, Ref) else Ref("!")
    if kind == "neg":
        v = evaluate(node[1], env)
        return -v
    if kind == "bin":
        a, b = evaluate(node[2], env), evaluate(node[3], env)
        if isinstance(a, Ref) or isinstance(b, Ref):
            return Ref("bin")
        op = node[1]
        if op == "+":
            return a + b
        if op == "-":
            return a - b
        if op == "*":
            return a * b
        if op == "/":
            return float("inf") if b == 0 else a / b
    if kind == "cond":
        c = evaluate(node[1], env)
        return evaluate(node[2] if c else node[3], env)
    if kind == "tpl":
        out = []
        for p in node[1]:
            v = evaluate(p, env)
            out.append(js_str(v))
        return "".join(out)
    if kind == "id":
        return env.lookup(node[1])
    if kind == "member":
        if node[1][0] == "id" and env.module is not None and node[1][1] in env.module.imports \
                and not env.local_has(node[1][1]):
            return env.module.resolve_import(node[1][1], node[2])
        obj = evaluate(node[1], env)
        if isinstance(obj, dict):
            return obj.get(node[2])
        if isinstance(obj, str) and node[2] in ("toLowerCase", "toUpperCase", "replace", "trim"):
            return ("method", obj, node[2])
        if isinstance(obj, Ref):
            return env.member(obj, node[2])
        return Ref(f"?.{node[2]}")
    if kind == "call":
        callee = evaluate(node[1], env)
        args = []
        for a in node[2]:
            if a[0] == "spread":
                args.extend(evaluate(a[1], env))
            else:
                args.append(evaluate(a, env))
        if isinstance(callee, Func):
            return call(callee, args)
        if isinstance(callee, tuple) and callee[0] == "method":
            s, name = callee[1], callee[2]
            if name == "toLowerCase":
                return s.lower()
            if name == "toUpperCase":
                return s.upper()
            if name == "trim":
                return s.strip()
            if name == "replace":
                if not isinstance(args[0], str):
                    raise ValueError("regex replace not supported")
                return s.replace(args[0], args[1], 1)
        return Ref("call")
    if kind == "array":
        out = []
        for it in node[1]:
            if it[0] == "spread":
                v = evaluate(it[1], env)
                if isinstance(v, Ref):
                    raise ValueError(f"cannot spread unresolved {v} into an array")
                out.extend(v)
            else:
                out.append(evaluate(it, env))
        return out
    if kind == "object":
        out = {}
        for key, val in node[1]:
            if key == "spread":
                v = evaluate(val, env)
                if isinstance(v, dict):
                    out.update(v)
                elif v is not None and not isinstance(v, Ref):
                    raise ValueError(f"cannot spread {v!r} into an object")
            else:
                out[key] = evaluate(val, env)
        return out
    if kind == "opaque":
        return Ref(node[1])
    raise ValueError(f"unknown node {node!r}")


def js_str(v):
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, float) and v.is_integer():
        return str(int(v))
    if v is None:
        return "undefined"
    if isinstance(v, list):
        return ",".join(js_str(x) for x in v)
    return str(v)


def call(fn, args):
    env = Env(fn.env)
    for i, (name, default) in enumerate(fn.params):
        v = args[i] if i < len(args) else None
        if v is None and default is not None:
            v = evaluate(default, fn.env)
        env.vars[name] = v
    return evaluate(fn.body, env)


class Env:
    def __init__(self, parent=None, module=None):
        self.vars = {}
        self.parent = parent
        self.module = module if module is not None else (parent.module if parent else None)

    def lookup(self, name):
        e = self
        while e is not None:
            if name in e.vars:
                v = e.vars[name]
                if callable(v) and not isinstance(v, (Func, Ref)):  # lazy declaration
                    v = v()
                    e.vars[name] = v
                return v
            e = e.parent
        return Ref(name)

    def local_has(self, name):
        """True if a function parameter (not a module-level declaration) shadows `name`."""
        e = self
        while e is not None and e.parent is not None:
            if name in e.vars:
                return True
            e = e.parent
        return False

    def member(self, ref, name):
        """`o.IMAGE_TOOLS` where `o = e.i(758489)` resolves to another module's export."""
        if self.module is not None:
            return self.module.resolve_import(ref.name, name)
        return Ref(f"{ref.name}.{name}")


# ---------------------------------------------------------------------------------------------
# Chunk: split into modules, find declarations, wire up imports and exports.

def matching(src, i, open_c, close_c):
    """Index just past the bracket matching src[i] (which must be open_c), skipping strings."""
    depth = 0
    j = i
    n = len(src)
    while j < n:
        c = src[j]
        if c in "\"'":
            _, j = read_string(src, j, c)
            continue
        if c == "`":
            k = j + 1
            while src[k] != "`":
                k += 2 if src[k] == "\\" else 1
            j = k + 1
            continue
        if src.startswith("//", j):
            j = src.index("\n", j)
            continue
        if c == "/" and src[j + 1:j + 2] != "/" and re.match(r"[=(,:\[!&|?{};]\s*$", src[max(0, j - 20):j]):
            # Regex literal: skip to the closing slash (outside a character class).
            k, in_cls = j + 1, False
            while True:
                ch = src[k]
                if ch == "\\":
                    k += 2
                    continue
                if ch == "[":
                    in_cls = True
                elif ch == "]":
                    in_cls = False
                elif ch == "/" and not in_cls:
                    break
                k += 1
            j = k + 1
            continue
        if c == open_c:
            depth += 1
        elif c == close_c:
            depth -= 1
            if depth == 0:
                return j + 1
        j += 1
    raise SyntaxError("unbalanced")


def parse_params(text, env):
    params = []
    for part in split_top(text):
        part = part.strip()
        if not part:
            continue
        if "=" in part:
            name, default = part.split("=", 1)
            params.append((name.strip(), Parser(tokenize(default.strip())).expr()))
        else:
            params.append((part, None))
    return params


def split_top(text):
    out, depth, cur = [], 0, []
    for c in text:
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        if c == "," and depth == 0:
            out.append("".join(cur))
            cur = []
        else:
            cur.append(c)
    out.append("".join(cur))
    return out


class Module:
    def __init__(self, chunk, src, start, end):
        self.chunk = chunk
        self.src = src
        self.start, self.end = start, end
        self.env = Env(module=self)
        self.imports = {}  # local var -> module export id
        self.body = src[start:end]
        self._scan()

    def _scan(self):
        body, base = self.body, self.start
        for m in re.finditer(r"\b([A-Za-z_$][\w$]*) = e\.i\((\d+)\)", body):
            self.imports[m.group(1)] = int(m.group(2))
        # Arrow factories: NAME = (params) => ({ ... })
        for m in re.finditer(r"\b([A-Za-z_$][\w$]*) = \(([^()]*(?:\([^()]*\)[^()]*)*)\) => \(\{", body):
            name, params = m.group(1), m.group(2)
            obj_start = base + m.end() - 1
            obj_end = matching(self.src, obj_start, "{", "}")
            self._declare_func(name, params, obj_start, obj_end)
        # Function factories: function NAME(params) { return { ... }; }
        for m in re.finditer(r"\bfunction ([A-Za-z_$][\w$]*)\(([^()]*)\) \{\s*return \{", body):
            name, params = m.group(1), m.group(2)
            obj_start = base + m.end() - 1
            obj_end = matching(self.src, obj_start, "{", "}")
            self._declare_func(name, params, obj_start, obj_end)
        # Arrays: NAME = [ ... ]
        for m in re.finditer(r"\b([A-Za-z_$][\w$]*) = \[", body):
            name = m.group(1)
            arr_start = base + m.end() - 1
            self.env.vars.setdefault(name, self._lazy_expr(arr_start))
        # Exports: e.s(["NAME", 0, var], id)
        for m in re.finditer(r'\be\.s\(\[\s*"(\w+)",\s*0,\s*([A-Za-z_$][\w$]*)\s*\],\s*(\d+)\)', body):
            self.chunk.exports.setdefault(int(m.group(3)), {})[m.group(1)] = (self, m.group(2))

    def _lazy_expr(self, start):
        def thunk():
            end = matching(self.src, start, self.src[start], "]" if self.src[start] == "[" else "}")
            node = Parser(tokenize(self.src, start, end)).expr()
            return evaluate(node, self.env)
        return thunk

    def _declare_func(self, name, params, obj_start, obj_end):
        env = self.env

        def thunk():
            node = Parser(tokenize(self.src, obj_start, obj_end)).expr()
            return Func(name, parse_params(params, env), node, env)
        env.vars[name] = thunk

    def resolve_import(self, local, name):
        if local in self.imports:
            exports = self.chunk.exports.get(self.imports[local], {})
            if name in exports:
                mod, expr = exports[name]
                node = Parser(tokenize(expr)).expr()
                return evaluate(node, mod.env)
        return Ref(f"{local}.{name}")


class Chunk:
    def __init__(self, src):
        self.src = src
        self.exports = {}
        self.modules = []
        for m in re.finditer(r"^  \(e\) => \{\n", src, re.M):
            start = m.end()
            end = src.index("\n  },\n", start)
            self.modules.append(Module(self, src, start, end))

    def module_with(self, text):
        for mod in self.modules:
            if text in mod.body:
                return mod
        raise KeyError(text)
