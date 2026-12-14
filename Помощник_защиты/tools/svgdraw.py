"""Мини-библиотека для диаграмм деятельности и классов в SVG (только стандартная библиотека Python).

Стиль повторяет рисунки «Функциональной спецификации»: голубые узлы, синие дорожки,
оранжевые условия переходов. Поверх добавлены «значки тестов»: какие автотесты
и ручные проверки покрывают действие, решение или класс.
"""
from html import escape

FONT = "DejaVu Sans, Arial, sans-serif"
C = dict(
    lane_head="#dce8f5", stroke="#2a62a8", text="#16202e", edge="#3b4556", guard="#b5470b",
    node="#dce8f5", white="#ffffff", muted="#55606e",
    auto_fill="#e2f3e4", auto_stroke="#2e7d32", auto_text="#1b5e20",
    man_fill="#e3edfb", man_stroke="#1f5fbf", man_text="#123e80",
    todo_fill="#f2f2f2", todo_stroke="#8a8f96", todo_text="#4d535a",
    bug_fill="#fdebd9", bug_stroke="#c25b00", bug_text="#8a3c00",
    test_head="#cfe9d3", test_body="#f3faf4",
)
BADGE = {  # вид значка: (заливка, рамка, текст, пунктир, префикс)
    "auto": (C["auto_fill"], C["auto_stroke"], C["auto_text"], None, "✔ "),
    "man": (C["man_fill"], C["man_stroke"], C["man_text"], None, "◆ "),
    "todo": (C["todo_fill"], C["todo_stroke"], C["todo_text"], "5,3", "○ "),
    "bug": (C["bug_fill"], C["bug_stroke"], C["bug_text"], None, "⚠ "),
}


def tw(text, fs):
    """Оценка ширины строки (DejaVu Sans)."""
    w = 0.0
    for ch in text:
        if ch in "ilI.,:;|'!()[]{} ":
            w += 0.34
        elif ch in "mwMWЖШЩЮжшщю":
            w += 0.86
        elif ch.isupper():
            w += 0.7
        else:
            w += 0.6
    return w * fs


def wrap(text, width, fs):
    out = []
    for para in text.split("\n"):
        line = ""
        for word in para.split(" "):
            cand = (line + " " + word).strip()
            if tw(cand, fs) <= width or not line:
                line = cand
            else:
                out.append(line)
                line = word
        out.append(line)
    return out


class Svg:
    def __init__(self, w, h):
        self.w, self.h = w, h
        self.parts = []

    def add(self, s):
        self.parts.append(s)

    def rect(self, x, y, w, h, fill, stroke, sw=2.2, rx=0, dash=None):
        d = f' stroke-dasharray="{dash}"' if dash else ""
        self.add(f'<rect x="{x:.1f}" y="{y:.1f}" width="{w:.1f}" height="{h:.1f}" rx="{rx}" '
                 f'fill="{fill}" stroke="{stroke}" stroke-width="{sw}"{d}/>')

    def text(self, x, y, s, fs=16, fill=None, anchor="middle", weight="normal", italic=False):
        st = ' font-style="italic"' if italic else ""
        self.add(f'<text x="{x:.1f}" y="{y:.1f}" font-family="{FONT}" font-size="{fs}" fill="{fill or C["text"]}" '
                 f'text-anchor="{anchor}" font-weight="{weight}"{st}>{escape(s)}</text>')

    def line(self, pts, color=None, sw=2.2, dash=None, arrow=True, open_arrow=False):
        color = color or C["edge"]
        d = " ".join(f"{'M' if i == 0 else 'L'}{x:.1f},{y:.1f}" for i, (x, y) in enumerate(pts))
        da = f' stroke-dasharray="{dash}"' if dash else ""
        self.add(f'<path d="{d}" fill="none" stroke="{color}" stroke-width="{sw}"{da}/>')
        if arrow and len(pts) >= 2:
            (x1, y1), (x2, y2) = pts[-2], pts[-1]
            import math
            a = math.atan2(y2 - y1, x2 - x1)
            L, W = 14, 6.5
            p1 = (x2 - L * math.cos(a) + W * math.sin(a), y2 - L * math.sin(a) - W * math.cos(a))
            p2 = (x2 - L * math.cos(a) - W * math.sin(a), y2 - L * math.sin(a) + W * math.cos(a))
            if open_arrow:
                self.add(f'<path d="M{p1[0]:.1f},{p1[1]:.1f} L{x2:.1f},{y2:.1f} L{p2[0]:.1f},{p2[1]:.1f}" '
                         f'fill="none" stroke="{color}" stroke-width="{sw}"/>')
            else:
                self.add(f'<path d="M{p1[0]:.1f},{p1[1]:.1f} L{x2:.1f},{y2:.1f} L{p2[0]:.1f},{p2[1]:.1f} Z" fill="{color}"/>')

    def save(self, path):
        body = "\n".join(self.parts)
        path.write_text(
            f'<svg xmlns="http://www.w3.org/2000/svg" width="{self.w}" height="{self.h}" '
            f'viewBox="0 0 {self.w} {self.h}">\n<rect width="100%" height="100%" fill="#ffffff"/>\n{body}\n</svg>\n',
            encoding="utf-8")


# ---------------------------------------------------------------------------------------------
# Значки тестов
BFS = 13.5  # кегль значков
BH = 24


def badge_w(kind, label):
    return tw(BADGE[kind][4] + label, BFS) * 1.08 + 18


def layout_badges(badges, width):
    """Раскладывает значки по строкам ширины width; возвращает [(x_off, row, kind, label, w)]."""
    rows, x, r = [], 0, 0
    for kind, label in badges:
        w = min(badge_w(kind, label), width)
        if x and x + w > width:
            r, x = r + 1, 0
        rows.append((x, r, kind, label, w))
        x += w + 6
    nrows = (rows[-1][1] + 1) if rows else 0
    return rows, nrows


def draw_badges(svg, items, x0, y0):
    for xo, r, kind, label, w in items:
        fill, stroke, txt, dash, pre = BADGE[kind]
        y = y0 + r * (BH + 5)
        svg.rect(x0 + xo, y, w, BH, fill, stroke, sw=1.4, rx=11, dash=dash)
        svg.text(x0 + xo + 8, y + 17, pre + label, fs=BFS, fill=txt, anchor="start")


def legend(svg, x, y, extra=None):
    items = [("auto", "автотест, пройден"), ("man", "ручная проверка выполнена"),
             ("todo", "запланировано (стабилизация, пилот)"), ("bug", "здесь найдена ошибка, исправлена")]
    svg.text(x, y + 17, "Значки:", fs=15, anchor="start", weight="bold")
    cx = x + 80
    for kind, label in items:
        w = badge_w(kind, label)
        fill, stroke, txt, dash, pre = BADGE[kind]
        svg.rect(cx, y, w, BH, fill, stroke, sw=1.4, rx=11, dash=dash)
        svg.text(cx + 8, y + 17, pre + label, fs=BFS, fill=txt, anchor="start")
        cx += w + 14
    if extra:
        svg.text(cx + 10, y + 17, extra, fs=14, anchor="start", fill=C["muted"])


# ---------------------------------------------------------------------------------------------
# Диаграмма деятельности
class Activity:
    HEAD = 70

    def __init__(self, title, lanes, height, top_note=None):
        self.title, self.lanes, self.height = title, lanes, height
        self.top = 70 if title else 0
        self.lx = []
        x = 0
        for _, w in lanes:
            self.lx.append(x)
            x += w
        self.width = x
        self.nodes = {}
        self.edges = []
        self.top_note = top_note

    def lane_cx(self, i):
        return self.lx[i] + self.lanes[i][1] / 2

    # --- узлы
    def action(self, nid, lane, y, text, badges=(), w=430, dx=0, fs=17):
        lines = wrap(text, w - 30, fs)
        items, nrows = layout_badges(badges, w - 24)
        h = 26 + len(lines) * (fs + 6) + (nrows * (BH + 5) + 6 if nrows else 0)
        cx = self.lane_cx(lane) + dx
        self.nodes[nid] = dict(kind="action", cx=cx, y=self.top + y, w=w, h=h, lines=lines, fs=fs, items=items)

    def decision(self, nid, lane, y, text, badges=(), w=330, h=120, dx=0, bside="below"):
        cx = self.lane_cx(lane) + dx
        items, nrows = layout_badges(badges, 300)
        self.nodes[nid] = dict(kind="decision", cx=cx, y=self.top + y, w=w, h=h,
                               lines=wrap(text, w * 0.62, 15), fs=15, items=items, bside=bside)

    def merge(self, nid, lane, y, dx=0):
        self.nodes[nid] = dict(kind="decision", cx=self.lane_cx(lane) + dx, y=self.top + y, w=64, h=64,
                               lines=[], fs=15, items=[], bside="below")

    def start(self, nid, lane, y, dx=0):
        self.nodes[nid] = dict(kind="start", cx=self.lane_cx(lane) + dx, y=self.top + y, w=34, h=34)

    def end(self, nid, lane, y, dx=0):
        self.nodes[nid] = dict(kind="end", cx=self.lane_cx(lane) + dx, y=self.top + y, w=40, h=40)

    def port(self, ref):
        nid, p = ref.split(".")
        n = self.nodes[nid]
        cx, y, w, h = n["cx"], n["y"], n["w"], n["h"]
        return {"t": (cx, y), "b": (cx, y + h), "l": (cx - w / 2, y + h / 2), "r": (cx + w / 2, y + h / 2),
                "cx": cx, "cy": y + h / 2}[p]

    def val(self, v, axis):
        if isinstance(v, str):
            p = self.port(v)
            if isinstance(p, tuple):
                return p[0] if axis == "x" else p[1]
            return p
        return v + (self.top if axis == "y" else 0)

    # --- переходы: [исходный порт, ("x"|"y", значение)…, целевой порт]
    def edge(self, *spec, label=None, lpos=None, dash=None):
        self.edges.append((spec, label, lpos, dash))

    def _route(self, spec):
        src, dst = spec[0], spec[-1]
        sp, dp = src.split(".")[1], dst.split(".")[1]
        a, b = self.port(src), self.port(dst)
        pts = [a]
        mids = spec[1:-1]
        if not mids:
            if sp == "b" and dp == "t":
                if abs(a[0] - b[0]) > 0.5:
                    my = (a[1] + b[1]) / 2
                    pts += [(a[0], my), (b[0], my)]
            elif sp in "lr" and dp == "t":
                pts.append((b[0], a[1]))
            elif sp == "b" and dp in "lr":
                pts.append((a[0], b[1]))
            elif sp in "lr" and dp in "lr":
                if sp == dp:
                    x = (max(a[0], b[0]) + 45) if sp == "r" else (min(a[0], b[0]) - 45)
                    pts += [(x, a[1]), (x, b[1])]
                elif abs(a[1] - b[1]) > 0.5:
                    tn = self.nodes[dst.split(".")[0]]
                    if tn["y"] + 12 < a[1] < tn["y"] + tn["h"] - 12:  # входим в бок узла прямо
                        b = (b[0], a[1])
                        pts.append(b)
                        return pts
                    mx = (a[0] + b[0]) / 2
                    pts += [(mx, a[1]), (mx, b[1])]
        else:
            cur = a
            for axis, v in mids:
                v = self.val(v, axis)
                cur = (v, cur[1]) if axis == "x" else (cur[0], v)
                pts.append(cur)
            last = pts[-1]
            if dp in "tb" and abs(last[0] - b[0]) > 0.5:
                pts.append((b[0], last[1]))
            elif dp in "lr" and abs(last[1] - b[1]) > 0.5:
                pts.append((last[0], b[1]))
        pts.append(b)
        return pts

    def render(self, path, legend_extra=None):
        H = self.top + self.height
        svg = Svg(self.width, H + 60)
        if self.title:
            svg.text(24, 44, self.title, fs=26, anchor="start", weight="bold")
            if self.top_note:
                svg.text(self.width - 24, 44, self.top_note, fs=15, anchor="end", fill=C["muted"])
        # дорожки
        for i, (name, w) in enumerate(self.lanes):
            x = self.lx[i]
            svg.rect(x, self.top, w, self.HEAD, C["lane_head"], C["stroke"], sw=2.5)
            svg.rect(x, self.top + self.HEAD, w, self.height - self.HEAD, "none", C["stroke"], sw=2.5)
            svg.text(x + w / 2, self.top + 44, name, fs=20, weight="bold")
        for spec, label, lpos, dash in self.edges:
            pts = self._route(spec)
            svg.line(pts, dash=dash)
            if label:
                if lpos:
                    lx, ly = self.val(lpos[0], "x") if isinstance(lpos[0], str) else lpos[0], \
                        self.val(lpos[1], "y")
                    svg.text(lx, ly, label, fs=16, fill=C["guard"], anchor="start", italic=True)
                else:
                    (x1, y1), (x2, y2) = pts[0], pts[1]
                    if abs(y1 - y2) < 1:  # горизонтально
                        lx = x1 + 10 if x2 > x1 else x1 - 10 - tw(label, 16)
                        svg.text(lx, y1 - 9, label, fs=16, fill=C["guard"], anchor="start", italic=True)
                    else:
                        svg.text(x1 + 10, y1 + 26, label, fs=16, fill=C["guard"], anchor="start", italic=True)
        for n in self.nodes.values():
            cx, y, w, h = n["cx"], n["y"], n["w"], n["h"]
            if n["kind"] == "action":
                svg.rect(cx - w / 2, y, w, h, C["node"], C["stroke"], sw=2.5, rx=18)
                ty = y + 18 + n["fs"]
                for ln in n["lines"]:
                    svg.text(cx, ty, ln, fs=n["fs"])
                    ty += n["fs"] + 6
                if n["items"]:
                    rw = max(xo + bw for xo, r, k, l, bw in n["items"] if r == 0)
                    draw_badges(svg, n["items"], cx - (w - 24) / 2 + ((w - 24) - rw) / 2 if len(
                        {r for _, r, *_ in n["items"]}) == 1 else cx - (w - 24) / 2, ty - 6)
            elif n["kind"] == "decision":
                pts = [(cx, y), (cx + w / 2, y + h / 2), (cx, y + h), (cx - w / 2, y + h / 2)]
                svg.add('<path d="M' + " L".join(f"{px:.1f},{py:.1f}" for px, py in pts) +
                        f' Z" fill="#ffffff" stroke="{C["stroke"]}" stroke-width="2.5"/>')
                ty = y + h / 2 - (len(n["lines"]) - 1) * 9 + 5
                for ln in n["lines"]:
                    svg.text(cx, ty, ln, fs=15)
                    ty += 19
                if n["items"]:
                    if n["bside"] == "below":
                        draw_badges(svg, n["items"], cx + 18, y + h + 6)
                    elif n["bside"] == "left":
                        rw = max(xo + bw for xo, r, k, l, bw in n["items"])
                        draw_badges(svg, n["items"], cx - 16 - rw, y + h + 6)
                    else:
                        draw_badges(svg, n["items"], cx + w / 2 - 30, y + h - 10)
            elif n["kind"] == "start":
                svg.add(f'<circle cx="{cx:.1f}" cy="{y + 17:.1f}" r="17" fill="{C["text"]}"/>')
            elif n["kind"] == "end":
                svg.add(f'<circle cx="{cx:.1f}" cy="{y + 20:.1f}" r="19" fill="#fff" stroke="{C["text"]}" stroke-width="2.5"/>')
                svg.add(f'<circle cx="{cx:.1f}" cy="{y + 20:.1f}" r="12" fill="{C["text"]}"/>')
        legend(svg, 20, H + 18, legend_extra)
        svg.save(path)


# ---------------------------------------------------------------------------------------------
# Диаграмма классов
class ClassDiagram:
    def __init__(self, title, w, h, note=None):
        self.svg = Svg(w, h)
        self.w, self.h = w, h
        self.boxes = {}
        self.title = title
        self.note = note
        self.svg.text(24, 44, title, fs=26, anchor="start", weight="bold")
        if note:
            self.svg.text(w - 24, 44, note, fs=15, anchor="end", fill=C["muted"])

    def cls(self, cid, x, y, w, name, attrs=(), methods=(), stereo=None, badges=(), test=False, fs=15,
            note=None):
        """Класс UML. test=True — тестовый класс (зелёный); badges — значки тестов в отдельном отделе."""
        head_fill = C["test_head"] if test else C["lane_head"]
        stroke = C["auto_stroke"] if test else C["stroke"]
        body = C["test_body"] if test else "#ffffff"
        hh = 52 if stereo else 40
        lh = fs + 8
        attrs = [a for a in attrs]
        a_h = (len(attrs) * lh + 12) if attrs else 12
        m_h = (len(methods) * lh + 12) if methods else 12
        items, nrows = layout_badges(badges, w - 20)
        b_h = (nrows * (BH + 5) + 36) if badges else 0
        n_lines = wrap(note, w - 24, 13.5) if note else []
        n_h = len(n_lines) * 19 + 12 if note else 0
        h = hh + a_h + m_h + b_h + n_h
        s = self.svg
        s.rect(x, y, w, h, body, stroke, sw=2.4)
        s.rect(x, y, w, hh, head_fill, stroke, sw=2.4)
        if stereo:
            s.text(x + w / 2, y + 19, f"«{stereo}»", fs=13, fill=C["muted"])
            s.text(x + w / 2, y + 42, name, fs=18, weight="bold")
        else:
            s.text(x + w / 2, y + 27, name, fs=18, weight="bold")
        cy = y + hh
        for a in attrs:
            s.text(x + 12, cy + lh, a, fs=fs, anchor="start")
            cy += lh
        cy = y + hh + a_h
        s.add(f'<line x1="{x}" y1="{cy}" x2="{x + w}" y2="{cy}" stroke="{stroke}" stroke-width="2"/>')
        for m in methods:
            s.text(x + 12, cy + lh, m, fs=fs, anchor="start")
            cy += lh
        cy = y + hh + a_h + m_h
        if badges:
            s.add(f'<line x1="{x}" y1="{cy}" x2="{x + w}" y2="{cy}" stroke="{stroke}" stroke-width="2"/>')
            s.text(x + 12, cy + 22, "Проверяется:", fs=14, anchor="start", weight="bold", fill=C["auto_text"])
            draw_badges(s, items, x + 10, cy + 30)
            cy += b_h
        if note:
            s.add(f'<line x1="{x}" y1="{cy}" x2="{x + w}" y2="{cy}" stroke="{stroke}" stroke-width="2"/>')
            ty = cy + 22
            for ln in n_lines:
                s.text(x + 12, ty, ln, fs=13.5, anchor="start", fill=C["muted"], italic=True)
                ty += 19
        self.boxes[cid] = (x, y, w, h)
        return h

    def p(self, ref):
        cid, side = ref.split(".", 1)
        x, y, w, h = self.boxes[cid]
        frac = 0.5
        if ":" in side:
            side, f = side.split(":")
            frac = float(f)
        return {"t": (x + w * frac, y), "b": (x + w * frac, y + h), "l": (x, y + h * frac), "r": (x + w, y + h * frac)}[side]

    def link(self, *spec, kind="assoc", label=None, lpos=None):
        pts = []
        for item in spec:
            if isinstance(item, str):
                pts.append(self.p(item))
            else:
                axis, v = item
                v = self.p(v)[0 if axis == "x" else 1] if isinstance(v, str) else v
                last = pts[-1]
                pts.append((v, last[1]) if axis == "x" else (last[0], v))
        # выпрямить последний сегмент
        if len(pts) >= 2:
            (x1, y1), (x2, y2) = pts[-2], pts[-1]
            if abs(x1 - x2) > 0.5 and abs(y1 - y2) > 0.5:
                pts.insert(-1, (x2, y1) if spec[-1].split(".", 1)[1][0] in "tb" else (x1, y2))
        if kind == "test":
            self.svg.line(pts, color=C["auto_stroke"], dash="7,5", open_arrow=True)
        elif kind == "dep":
            self.svg.line(pts, dash="7,5", open_arrow=True)
        elif kind == "own":
            self.svg.line(pts, open_arrow=True)
        else:
            self.svg.line(pts, arrow=False)
        if label:
            lx, ly = lpos if lpos else ((pts[0][0] + pts[1][0]) / 2 + 8, (pts[0][1] + pts[1][1]) / 2 - 8)
            col = C["auto_text"] if kind == "test" else C["muted"]
            self.svg.text(lx, ly, label, fs=14, fill=col, anchor="start", italic=True)

    def save(self, path, legend_y=None, extra=None):
        legend(self.svg, 20, legend_y or self.h - 44, extra)
        self.svg.save(path)
