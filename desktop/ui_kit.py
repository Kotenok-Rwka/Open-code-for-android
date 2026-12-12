"""Современные элементы интерфейса Aurora для Tkinter.

Tkinter не умеет скруглять углы сам, поэтому кнопки, карточки и пузыри чата
рисуются на Canvas: мягкое скругление, наведение, нажатие и выключенное
состояние. Стиль тот же, что в мобильной теме Aurora: холодный фон, тонкая
обводка, крупные радиусы и один яркий акцент.
"""

import tkinter as tk
import tkinter.font as tkfont


def _points(x1, y1, x2, y2, r):
    """12 точек для сглаженного прямоугольника: smooth даёт дуги на углах."""
    return [
        x1 + r, y1, x2 - r, y1, x2, y1 + r, x2, y2 - r,
        x2 - r, y2, x1 + r, y2, x1, y2 - r, x1, y1 + r,
    ]


def round_rect(canvas, x1, y1, x2, y2, r, **kw):
    return canvas.create_polygon(_points(x1, y1, x2, y2, r), smooth=True,
                                 splinesteps=24, **kw)


def mix(color, other, amount):
    """Смешивает два цвета #rrggbb; amount 0 — color, 1 — other."""
    def part(c):
        c = c.lstrip("#")
        return int(c[0:2], 16), int(c[2:4], 16), int(c[4:6], 16)
    a, b = part(color), part(other)
    return "#%02x%02x%02x" % tuple(round(x + (y - x) * amount) for x, y in zip(a, b))


class RoundedButton(tk.Canvas):
    """Кнопка со скруглением, наведением, фокусом и состояниями normal/disabled.

    Кнопка входит в обход по Tab и работает с клавиатуры: Enter или пробел
    нажимают её так же, как мышь. Фокус виден тонкой рамкой.
    """

    def __init__(self, parent, text, command, *, fill, hover, fg, radius=11,
                 height=34, padx=16, font=None, parent_bg=None, anchor="center",
                 disabled_fill=None, disabled_fg=None, outline=None, focus_color=None):
        bg = parent_bg or parent.cget("bg")
        self._font = font or tkfont.Font(family="DejaVu Sans", size=10)
        width = self._font.measure(text) + padx * 2
        super().__init__(parent, bg=bg, highlightthickness=0, bd=0,
                         height=height, width=width, cursor="hand2", takefocus=1)
        self.text = text
        self.command = command
        self.fill = fill
        self.hover_fill = hover
        self.fg = fg
        self.radius = radius
        self.padx = padx
        self.anchor = anchor
        self.outline = outline
        self.focus_color = focus_color or fg
        self.disabled_fill = disabled_fill or mix(fill, bg, 0.55)
        self.disabled_fg = disabled_fg or mix(fg, bg, 0.55)
        self.state = "normal"
        self._hover = False
        self._focused = False
        self.bind("<Configure>", lambda e: self._draw())
        self.bind("<Enter>", self._enter)
        self.bind("<Leave>", self._leave)
        self.bind("<Button-1>", self._press)
        self.bind("<ButtonRelease-1>", self._release)
        self.bind("<FocusIn>", self._focus_in)
        self.bind("<FocusOut>", self._focus_out)
        for seq in ("<Return>", "<KP_Enter>", "<space>"):
            self.bind(seq, self._key)

    def invoke(self):
        """Нажать кнопку кодом: так же, как отпускание левой кнопки мыши."""
        if self.state != "normal":
            return "break"
        self._hover = True
        self._draw()
        if self.command:
            self.command()
        return "break"

    def _key(self, _e=None):
        return self.invoke()

    def _focus_in(self, _e=None):
        self._focused = True
        self._draw()

    def _focus_out(self, _e=None):
        self._focused = False
        self._draw()

    def _enter(self, _e=None):
        self._hover = True
        self._draw()

    def _leave(self, _e=None):
        self._hover = False
        self._draw()

    def _press(self, _e=None):
        if self.state != "normal":
            return
        self._hover = False
        self._draw()

    def _release(self, _e=None):
        if self.state != "normal":
            return
        self._hover = True
        self._draw()
        if self.command:
            self.command()

    def configure(self, cnf=None, **kw):
        redraw = False
        if "state" in kw:
            self.state = str(kw.pop("state"))
            self.configure(cursor="hand2" if self.state == "normal" else "arrow")
            redraw = True
        if "text" in kw:
            self.text = str(kw.pop("text"))
            self.configure(width=self._font.measure(self.text) + self.padx * 2)
            redraw = True
        if kw or cnf:
            super().configure(cnf, **kw)
        if redraw:
            self._draw()
        return None

    config = configure

    def _draw(self):
        self.delete("all")
        w = self.winfo_width() if self.winfo_width() > 1 else self.winfo_reqwidth()
        h = self.winfo_height() if self.winfo_height() > 1 else self.winfo_reqheight()
        if self.state != "normal":
            fill, fg = self.disabled_fill, self.disabled_fg
        elif self._hover or self._focused:
            fill, fg = self.hover_fill, self.fg
        else:
            fill, fg = self.fill, self.fg
        round_rect(self, 1, 1, w - 1, h - 1, self.radius, fill=fill,
                   outline=self.outline or "", width=1)
        if self._focused:
            round_rect(self, 3, 3, w - 3, h - 3, max(2, self.radius - 3),
                       fill="", outline=self.focus_color, width=2)
        if self.anchor == "w":
            self.create_text(16, h / 2, text=self.text, fill=fg, font=self._font, anchor="w")
        else:
            self.create_text(w / 2, h / 2, text=self.text, fill=fg, font=self._font,
                             anchor="center")


class NavButton(tk.Canvas):
    """Пункт бокового меню: плашка при наведении, акцентная полоска у активного.

    Пункт входит в обход по Tab; Enter или пробел открывают раздел.
    """

    def __init__(self, parent, text, command, *, bg, fill, hover, fg, accent, height=34,
                 font=None):
        super().__init__(parent, bg=bg, highlightthickness=0, bd=0, height=height,
                         cursor="hand2", takefocus=1)
        self.font = font or ("DejaVu Sans", 10)
        self.text = text
        self.command = command
        self.fill = fill
        self.hover_fill = hover
        self.fg = fg
        self.accent = accent
        self.bg = bg
        self.active = False
        self._hover = False
        self._focused = False
        self.bind("<Configure>", lambda e: self._draw())
        self.bind("<Enter>", lambda e: self._set_hover(True))
        self.bind("<Leave>", lambda e: self._set_hover(False))
        self.bind("<Button-1>", lambda e: (self.focus_set(), self.command()))
        self.bind("<FocusIn>", lambda e: self._set_focus(True))
        self.bind("<FocusOut>", lambda e: self._set_focus(False))
        for seq in ("<Return>", "<KP_Enter>", "<space>"):
            self.bind(seq, self._key)

    def invoke(self):
        if self.command:
            self.command()
        return "break"

    def _key(self, _e=None):
        return self.invoke()

    def _set_hover(self, value):
        self._hover = value
        self._draw()

    def _set_focus(self, value):
        self._focused = value
        self._draw()

    def set_active(self, active):
        self.active = bool(active)
        self._draw()

    def _draw(self):
        self.delete("all")
        w = self.winfo_width() if self.winfo_width() > 1 else self.winfo_reqwidth()
        h = self.winfo_height() if self.winfo_height() > 1 else self.winfo_reqheight()
        if self.active:
            fill, fg = self.fill, self.accent
        elif self._hover or self._focused:
            fill, fg = self.hover_fill, self.fg
        else:
            fill, fg = self.bg, self.fg
        if self.active or self._hover or self._focused:
            round_rect(self, 2, 2, w - 2, h - 2, 10, fill=fill, outline="")
        if self.active:
            round_rect(self, 2, h / 2 - 8, 5, h / 2 + 8, 1, fill=self.accent, outline="")
        if self._focused:
            round_rect(self, 3, 3, w - 3, h - 3, 8, fill="", outline=self.accent, width=1)
        self.create_text(18, h / 2, text=self.text, fill=fg, font=self.font, anchor="w")


class ChatBubble(tk.Canvas):
    """Пузырь сообщения: текст переносится по словам, карточка скруглена."""

    def __init__(self, parent, role, text, *, bg, fill, outline, fg, label_fg,
                 font, label_font, max_width=760, radius=16, padx=16, pady=12,
                 align="w"):
        super().__init__(parent, bg=bg, highlightthickness=0, bd=0)
        self.align = align
        self.radius = radius
        self._padx = padx
        head = "Вы" if role == "user" else "PocketCode"
        label = self.create_text(padx, pady, text=head, fill=label_fg,
                                 font=label_font, anchor="nw")
        body = self.create_text(padx, pady + 20, text=text, fill=fg, font=font,
                                anchor="nw", width=max(280, max_width))
        bbox = self.bbox(body) or (0, 0, 280, 0)
        label_box = self.bbox(label) or (0, 0, 80, 0)
        width = min(max_width + padx * 2, max(bbox[2], label_box[2]) + padx * 2)
        height = bbox[3] + pady
        self.configure(width=width, height=height)
        self._fill = fill
        self._outline = outline
        self._box = (width, height)
        self.bind("<Configure>", lambda e: self._paint())

    def _paint(self):
        w = self.winfo_width() if self.winfo_width() > 1 else self._box[0]
        h = self.winfo_height() if self.winfo_height() > 1 else self._box[1]
        back = round_rect(self, 1, 1, w - 1, h - 1, self.radius,
                          fill=self._fill, outline=self._outline, width=1)
        self.tag_lower(back)


def card(parent, *, bg, fill, outline, radius=14, padx=14, pady=12):
    """Скруглённая карточка: возвращает (внешний Canvas, внутренний Frame)."""
    outer = tk.Canvas(parent, bg=bg, highlightthickness=0, bd=0)
    body = tk.Frame(outer, bg=fill)
    win = outer.create_window(padx, pady, window=body, anchor="nw")

    def paint(_e=None):
        w = max(outer.winfo_width(), body.winfo_reqwidth() + padx * 2)
        h = body.winfo_reqheight() + pady * 2
        outer.configure(height=h)
        outer.itemconfigure(win, width=max(40, w - padx * 2))
        outer.delete("card")
        back = round_rect(outer, 1, 1, w - 1, h - 1, radius, fill=fill,
                          outline=outline, width=1, tags="card")
        outer.tag_lower(back)

    body.bind("<Configure>", paint)
    outer.bind("<Configure>", paint)
    return outer, body
