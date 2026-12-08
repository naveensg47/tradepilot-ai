#!/usr/bin/env python3
"""Generates the low-fidelity page wireframes in docs/design/wireframes/*.svg.

Why a script instead of hand-drawn files: every page shares the same app shell (top bar and left
sidebar). Drawing that once here keeps all pages consistent, and a change to the shell is one edit.
The SVG files are the reviewable output (GitHub shows them); tools/render-wireframes.sh turns them
into PNGs for the Word document.

Wireframes are deliberately grey boxes and labels: they fix layout, content and navigation, not
colours or fonts. Visual design follows the Phase 1 dark theme when each page is built.

Usage: python3 docs/design/tools/make_wireframes.py   (standard library only, Python 3.9+)
"""
from __future__ import annotations

import logging
from html import escape
from pathlib import Path

log = logging.getLogger("wireframes")

WIDTH, HEIGHT = 1280, 800
TOP_BAR_H = 56
SIDEBAR_W = 210
CONTENT_X = SIDEBAR_W + 24
CONTENT_Y = TOP_BAR_H + 20
CONTENT_W = WIDTH - CONTENT_X - 24

INK = "#1a1a1a"
MUTED = "#6b7280"
LINE = "#9ca3af"
FILL = "#f3f4f6"
ACCENT = "#1f4e79"
ACCENT_LIGHT = "#dbe9f6"
NOTE_FILL = "#fff4d6"
NOTE_LINE = "#c9a227"

NAV_ITEMS = [
    ("dashboard", "Dashboard"),
    ("autopilot", "Autopilot"),
    ("markets", "Markets"),
    ("ai", "AI Insights"),
    ("positions", "Positions & Orders"),
    ("trade", "Trade"),
    ("strategies", "Strategies & Backtest"),
    ("reports", "Portfolio / Reports"),
    ("settings", "Settings"),
]


class Canvas:
    """Collects SVG elements for one wireframe and writes them as a single file."""

    def __init__(self, title: str) -> None:
        """Starts an empty white canvas; title becomes the SVG <title> for accessibility."""
        self.parts: list[str] = [f"<title>{escape(title)}</title>",
                                 f'<rect width="{WIDTH}" height="{HEIGHT}" fill="#ffffff"/>']

    def rect(self, x, y, w, h, fill=FILL, stroke=LINE, rx=6, dash=False, width=1.2) -> None:
        """Draws a rectangle; dash=True marks something optional or coming later."""
        d = ' stroke-dasharray="6 4"' if dash else ""
        self.parts.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{rx}" fill="{fill}" '
                          f'stroke="{stroke}" stroke-width="{width}"{d}/>')

    def text(self, x, y, s, size=14, color=INK, weight="normal", anchor="start", italic=False) -> None:
        """Writes one line of text with its baseline at y."""
        style = ' font-style="italic"' if italic else ""
        self.parts.append(f'<text x="{x}" y="{y}" font-size="{size}" fill="{color}" font-weight="{weight}" '
                          f'text-anchor="{anchor}"{style}>{escape(s)}</text>')

    def line(self, x1, y1, x2, y2, color=LINE, width=1.0) -> None:
        """Draws a straight line (table rules, separators)."""
        self.parts.append(f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{color}" stroke-width="{width}"/>')

    def panel(self, x, y, w, h, title: str | None = None, dash=False) -> None:
        """Draws a content panel with an optional heading in its top-left corner."""
        self.rect(x, y, w, h, fill="#ffffff", dash=dash)
        if title:
            self.text(x + 14, y + 24, title, size=14, weight="bold")

    def button(self, x, y, w, label, primary=False, h=34) -> None:
        """Draws a button; primary buttons are filled with the accent colour."""
        if primary:
            self.rect(x, y, w, h, fill=ACCENT, stroke=ACCENT, rx=6)
            self.text(x + w / 2, y + h / 2 + 5, label, size=13, color="#ffffff", weight="bold", anchor="middle")
        else:
            self.rect(x, y, w, h, fill="#ffffff", stroke=ACCENT, rx=6)
            self.text(x + w / 2, y + h / 2 + 5, label, size=13, color=ACCENT, weight="bold", anchor="middle")

    def field(self, x, y, w, label, placeholder="", h=34) -> None:
        """Draws a labelled input field."""
        self.text(x, y - 6, label, size=12, color=MUTED)
        self.rect(x, y, w, h, fill="#ffffff", rx=4)
        if placeholder:
            self.text(x + 10, y + h / 2 + 5, placeholder, size=13, color=MUTED)

    def tabs(self, x, y, labels: list[str], active: int = 0) -> None:
        """Draws a row of tabs with the active one underlined."""
        cx = x
        for i, label in enumerate(labels):
            w = 22 + len(label) * 7.6
            self.text(cx + 10, y + 18, label, size=13, color=ACCENT if i == active else MUTED,
                      weight="bold" if i == active else "normal")
            if i == active:
                self.line(cx + 4, y + 28, cx + w - 4, y + 28, color=ACCENT, width=3)
            cx += w + 6
        self.line(x, y + 29, x + max(cx - x, 10), y + 29, color=LINE)

    def tile(self, x, y, w, label, value, sub="") -> None:
        """Draws a KPI tile: small label, large value, optional sub-text."""
        self.rect(x, y, w, 86, fill="#ffffff")
        self.text(x + 14, y + 24, label, size=12, color=MUTED)
        self.text(x + 14, y + 56, value, size=22, weight="bold")
        if sub:
            self.text(x + 14, y + 76, sub, size=11, color=MUTED)

    def table(self, x, y, w, headers: list[str], rows: list[list[str]], row_h=30) -> int:
        """Draws a simple table and returns the y just below it."""
        col_w = w / len(headers)
        self.rect(x, y, w, row_h, fill=FILL, rx=0)
        for i, h in enumerate(headers):
            self.text(x + 10 + i * col_w, y + 20, h, size=12, color=MUTED, weight="bold")
        cy = y + row_h
        for r in rows:
            for i, cell in enumerate(r):
                self.text(x + 10 + i * col_w, cy + 20, cell, size=13)
            cy += row_h
            self.line(x, cy, x + w, cy)
        return cy

    def chart(self, x, y, w, h, label="", candles=False) -> None:
        """Draws a chart placeholder: axes and a zig-zag line, or simple candles."""
        self.rect(x, y, w, h, fill="#ffffff")
        if label:
            self.text(x + 14, y + 22, label, size=12, color=MUTED)
        top, bottom = y + 36, y + h - 24
        self.line(x + 14, bottom, x + w - 60, bottom)
        self.line(x + w - 60, top, x + w - 60, bottom)
        pattern = [0.55, 0.62, 0.48, 0.58, 0.40, 0.35, 0.45, 0.30, 0.38, 0.25, 0.33, 0.42, 0.36, 0.28, 0.22]
        n = len(pattern)
        step = (w - 90) / (n - 1)
        span = bottom - top
        if candles:
            for i in range(n - 1):
                a, b = pattern[i], pattern[i + 1]
                cx = x + 26 + i * step
                y1, y2 = top + a * span, top + b * span
                up = b < a
                color = "#16a34a" if up else "#dc2626"
                self.line(cx, min(y1, y2) - 10, cx, max(y1, y2) + 10, color=color)
                self.rect(cx - 6, min(y1, y2), 12, max(abs(y2 - y1), 3), fill=color, stroke=color, rx=1)
        else:
            pts = " ".join(f"{x + 20 + i * step:.0f},{top + p * span:.0f}" for i, p in enumerate(pattern))
            self.parts.append(f'<polyline points="{pts}" fill="none" stroke="{ACCENT}" stroke-width="2"/>')

    def note(self, x, y, w, lines: list[str]) -> None:
        """Draws a yellow sticky note explaining behaviour that a static picture cannot show."""
        h = 16 + 18 * len(lines)
        self.rect(x, y, w, h, fill=NOTE_FILL, stroke=NOTE_LINE, rx=4)
        for i, s in enumerate(lines):
            self.text(x + 10, y + 22 + i * 18, s, size=12, color="#5c4a00")

    def phase_badge(self, label: str, built=False) -> None:
        """Marks in the top-right corner which phase the page lands in."""
        w = 24 + len(label) * 7.2
        x = WIDTH - w - 24
        fill, color = (ACCENT, "#ffffff") if built else ("#ffffff", ACCENT)
        self.rect(x, TOP_BAR_H + 14, w, 26, fill=fill, stroke=ACCENT, rx=13, dash=not built)
        self.text(x + w / 2, TOP_BAR_H + 32, label, size=12, color=color, weight="bold", anchor="middle")

    def shell(self, active: str, page_title: str) -> None:
        """Draws the signed-in app shell: top bar, left sidebar with the active page, page heading."""
        self.rect(0, 0, WIDTH, TOP_BAR_H, fill=ACCENT, stroke=ACCENT, rx=0)
        self.text(24, 35, "TradePilot AI", size=18, color="#ffffff", weight="bold")
        self.rect(300, 12, 400, 32, fill="#ffffff", stroke="#ffffff", rx=16)
        self.text(318, 33, "Search instruments (BTCUSD, XAUTUSD...)", size=13, color=MUTED)
        # Kill switch is on every page (ADR-0014): one click plus a confirmation.
        self.rect(716, 13, 130, 30, fill="#dc2626", stroke="#dc2626", rx=15)
        self.text(781, 33, "■ Kill switch", size=12, color="#ffffff", weight="bold", anchor="middle")
        self.rect(860, 15, 120, 26, fill="#2d6aa3", stroke="#2d6aa3", rx=13)
        self.text(920, 33, "TESTNET", size=12, color="#ffffff", weight="bold", anchor="middle")
        self.text(1000, 33, "● Live", size=13, color="#bbf7d0")
        self.text(1080, 33, "🔔", size=15, color="#ffffff")
        self.text(1120, 33, "Naveen ▾", size=14, color="#ffffff")
        self.rect(0, TOP_BAR_H, SIDEBAR_W, HEIGHT - TOP_BAR_H, fill=FILL, stroke=FILL, rx=0)
        y = TOP_BAR_H + 24
        for key, label in NAV_ITEMS:
            if key == active:
                self.rect(10, y - 4, SIDEBAR_W - 20, 34, fill=ACCENT_LIGHT, stroke=ACCENT, rx=6)
                self.text(26, y + 18, label, size=14, color=ACCENT, weight="bold")
            else:
                self.text(26, y + 18, label, size=14, color=INK)
            y += 44
        self.text(26, HEIGHT - 24, "Feed: Delta ● connected", size=12, color=MUTED)
        self.text(CONTENT_X, CONTENT_Y + 22, page_title, size=22, weight="bold")

    def save(self, path: Path) -> None:
        """Writes the SVG file."""
        body = "\n  ".join(self.parts)
        path.write_text(
            f'<svg xmlns="http://www.w3.org/2000/svg" width="{WIDTH}" height="{HEIGHT}" '
            f'viewBox="0 0 {WIDTH} {HEIGHT}" font-family="Arial, Helvetica, sans-serif">\n  {body}\n</svg>\n',
            encoding="utf-8")
        log.info("wrote %s", path.name)


# Content area helpers: everything below the page heading.
TOP = CONTENT_Y + 50


def login() -> Canvas:
    """Sign in, Sign up and the later two-factor step, side by side (no app shell before sign-in)."""
    c = Canvas("Sign in and sign up")
    c.rect(0, 0, WIDTH, HEIGHT, fill=FILL, stroke=FILL, rx=0)
    c.text(WIDTH / 2, 70, "TradePilot AI", size=28, weight="bold", anchor="middle")
    c.text(WIDTH / 2, 98, "Disciplined AI autopilot trading on Delta Exchange India (testnet)", size=14, color=MUTED, anchor="middle")
    c.phase_badge("Sign in Phase 2 · sign up Phase 4")
    w, y = 360, 140
    # Sign in
    x = 60
    c.panel(x, y, w, 430, "Sign in")
    c.field(x + 24, y + 70, w - 48, "Email", "you@example.com")
    c.field(x + 24, y + 140, w - 48, "Password", "••••••••")
    c.button(x + 24, y + 200, w - 48, "Sign in", primary=True)
    c.text(x + 24, y + 264, "Forgot password?", size=13, color=ACCENT)
    c.text(x + 24, y + 294, "New here? Create an account →", size=13, color=ACCENT)
    c.note(x + 24, y + 330, w - 48, ["5 wrong passwords lock the account", "for 15 minutes (security baseline)."])
    # Sign up
    x = 460
    c.panel(x, y, w, 430, "Create account")
    c.field(x + 24, y + 70, w - 48, "Name", "")
    c.field(x + 24, y + 140, w - 48, "Email", "")
    c.field(x + 24, y + 210, w - 48, "Password (min 12 characters)", "")
    c.rect(x + 24, y + 262, 16, 16, fill="#ffffff", rx=2)
    c.text(x + 48, y + 275, "I understand this is testnet paper trading", size=12)
    c.button(x + 24, y + 300, w - 48, "Create account", primary=True)
    c.text(x + 24, y + 364, "Already have an account? Sign in →", size=13, color=ACCENT)
    # 2FA (later)
    x = 860
    c.panel(x, y, w, 300, "Two-factor code", dash=True)
    c.text(x + 24, y + 56, "Enter the 6-digit code from your", size=13, color=MUTED)
    c.text(x + 24, y + 76, "authenticator app.", size=13, color=MUTED)
    for i in range(6):
        c.rect(x + 24 + i * 52, y + 100, 42, 50, fill="#ffffff", rx=4)
    c.button(x + 24, y + 176, w - 48, "Verify", primary=True)
    c.text(x + 24, y + 240, "Use a backup code instead", size=13, color=ACCENT)
    c.text(x + 24, y + 284, "Later phase", size=12, color=MUTED, italic=True)
    c.note(860, 460, 360, ["After sign-in: go to Dashboard, or to", "Settings › Exchange connections if no", "Delta key is connected yet."])
    return c


def dashboard() -> Canvas:
    """Home page: account summary, open positions, latest AI signals, watchlist."""
    c = Canvas("Dashboard")
    c.shell("dashboard", "Dashboard")
    c.phase_badge("Phase 4, grows each phase")
    tw = (CONTENT_W - 3 * 16) / 4
    for i, (label, value, sub) in enumerate([
        ("Balance (testnet)", "₹ 1,00,000.00", "Available ₹ 82,400"),
        ("Today's P&L", "+₹ 1,250.40", "+1.25%"),
        ("Open positions", "2", "1 long · 1 short"),
        ("Daily loss limit used", "18%", "of ₹ 3,000 max"),
    ]):
        c.tile(CONTENT_X + i * (tw + 16), TOP, tw, label, value, sub)
    y = TOP + 106
    lw = CONTENT_W * 0.62
    c.panel(CONTENT_X, y, lw, 250, "Open positions")
    c.table(CONTENT_X + 14, y + 40, lw - 28, ["Symbol", "Side", "Size", "Entry", "Mark", "P&L"],
            [["BTCUSD", "Long", "10", "66,800", "67,010", "+₹ 840"],
             ["XAUTUSD", "Short", "5", "3,540", "3,521", "+₹ 410"]])
    c.text(CONTENT_X + 14, y + 230, "View all in Positions & Orders →", size=13, color=ACCENT)
    rx = CONTENT_X + lw + 16
    rw = CONTENT_W - lw - 16
    c.panel(rx, y, rw, 250, "Latest AI signals")
    for i, (sym, side, conf, ago) in enumerate([("BTCUSD", "Long", "72%", "12 min ago"),
                                                 ("XAUTUSD", "Hold", "—", "1 h ago")]):
        yy = y + 44 + i * 74
        c.rect(rx + 14, yy, rw - 28, 62, fill=FILL)
        c.text(rx + 26, yy + 24, f"{sym} · {side}", size=14, weight="bold")
        c.text(rx + 26, yy + 46, f"Confidence {conf} · {ago}", size=12, color=MUTED)
        c.button(rx + rw - 106, yy + 14, 80, "Review", h=32)
    c.text(rx + 14, y + 230, "All signals in AI Insights →", size=13, color=ACCENT)
    y += 266
    c.panel(CONTENT_X, y, CONTENT_W, HEIGHT - y - 20, "Watchlist (live)")
    for i, (sym, px, ch) in enumerate([("BTCUSD", "67,010.5", "+0.8%"), ("XAUTUSD", "3,520.4", "−0.3%")]):
        x = CONTENT_X + 14 + i * 300
        c.rect(x, y + 40, 280, 60, fill=FILL)
        c.text(x + 14, y + 66, sym, size=13, weight="bold")
        c.text(x + 14, y + 88, f"{px}   {ch}", size=13)
    c.text(CONTENT_X + 640, y + 76, "Click a symbol → Instrument detail", size=12, color=MUTED, italic=True)
    return c


def markets() -> Canvas:
    """Markets: the Phase 1 page (price cards and live chart) inside the new shell."""
    c = Canvas("Markets")
    c.shell("markets", "Markets")
    c.phase_badge("Built in Phase 1", built=True)
    cw = 300
    for i, (sym, px, mark) in enumerate([("BTCUSD", "66,999.5", "66,999.84"), ("XAUTUSD", "3,520.4", "3,520.68")]):
        x = CONTENT_X + i * (cw + 16)
        c.rect(x, TOP, cw, 200, fill="#ffffff", stroke=ACCENT if i == 0 else LINE, width=2 if i == 0 else 1.2)
        c.text(x + 16, TOP + 30, sym, size=16, weight="bold")
        c.text(x + 16, TOP + 70, px, size=28, weight="bold", color="#dc2626" if i == 0 else "#16a34a")
        for j, (k, v) in enumerate([("Mark", mark), ("Bid / Ask", "…"), ("Spread", "1"), ("24h volume", "1.52K")]):
            c.text(x + 16, TOP + 102 + j * 24, k, size=12, color=MUTED)
            c.text(x + cw - 16, TOP + 102 + j * 24, v, size=12, anchor="end")
    x = CONTENT_X + 2 * (cw + 16)
    c.rect(x, TOP, 180, 200, fill="#ffffff", dash=True)
    c.text(x + 90, TOP + 104, "+ Follow instrument", size=13, color=ACCENT, anchor="middle")
    c.text(x + 90, TOP + 124, "(Phase 2)", size=12, color=MUTED, anchor="middle", italic=True)
    c.chart(CONTENT_X, TOP + 220, CONTENT_W, HEIGHT - TOP - 240, "BTCUSD last price, live (since this page opened)")
    c.note(CONTENT_X + CONTENT_W - 400, TOP + 232, 320,
           ["Phase 2 adds: click a card to open", "Instrument detail; '+ Follow' to add", "instruments. Cards and chart stay as built."])
    return c


def instrument() -> Canvas:
    """Instrument detail: candle chart, order book, recent trades and Buy / Sell entry points."""
    c = Canvas("Instrument detail")
    c.shell("markets", "Markets › BTCUSD")
    c.phase_badge("Phase 2")
    c.text(CONTENT_X, TOP + 6, "66,999.5", size=26, weight="bold")
    c.text(CONTENT_X + 150, TOP + 6, "+0.8% 24h · Funding 0.01% · Regime: TRENDING UP", size=13, color=MUTED)
    c.button(WIDTH - 24 - 220, TOP - 14, 100, "Buy / Long", primary=True)
    c.button(WIDTH - 24 - 110, TOP - 14, 110, "Sell / Short")
    cw = CONTENT_W * 0.68
    c.tabs(CONTENT_X, TOP + 20, ["1m", "5m", "15m", "1h", "4h", "1D"], active=3)
    c.chart(CONTENT_X, TOP + 60, cw, 420, "Candles (closed + live) · AI signal markers", candles=True)
    c.panel(CONTENT_X, TOP + 496, cw, HEIGHT - TOP - 516,
            "Indicators and context (Phase 2): RSI 14 · EMA 20/50 · ATR · open interest · news (Phase 3)")
    rx = CONTENT_X + cw + 16
    rw = CONTENT_W - cw - 16
    c.panel(rx, TOP + 20, rw, 330, "Order book")
    for i in range(5):
        c.text(rx + 14, TOP + 66 + i * 22, f"{67005 + 5 * (4 - i):,}.0", size=12, color="#dc2626")
        c.text(rx + rw - 14, TOP + 66 + i * 22, f"{(i + 1) * 120}", size=12, anchor="end")
    c.line(rx + 14, TOP + 176, rx + rw - 14, TOP + 176)
    for i in range(5):
        c.text(rx + 14, TOP + 198 + i * 22, f"{66995 - 5 * i:,}.0", size=12, color="#16a34a")
        c.text(rx + rw - 14, TOP + 198 + i * 22, f"{(5 - i) * 90}", size=12, anchor="end")
    c.panel(rx, TOP + 366, rw, HEIGHT - TOP - 386, "Recent trades")
    for i in range(5):
        c.text(rx + 14, TOP + 410 + i * 22, f"12:0{i}:1{i}   66,99{i}.5   {i + 1}", size=12, color=MUTED)
    return c


def trade() -> Canvas:
    """Trade: order ticket with a live risk check, and the open orders for the symbol."""
    c = Canvas("Trade")
    c.shell("trade", "Trade")
    c.phase_badge("Phase 4")
    lw = CONTENT_W * 0.58
    c.chart(CONTENT_X, TOP, lw, 360, "BTCUSD · 15m", candles=True)
    c.panel(CONTENT_X, TOP + 376, lw, HEIGHT - TOP - 396, "Open orders · BTCUSD")
    c.table(CONTENT_X + 14, TOP + 416, lw - 28, ["Type", "Side", "Size", "Price", "Status", ""],
            [["Limit", "Buy", "5", "66,500", "Open", "Cancel"],
             ["Stop-loss", "Sell", "10", "66,000", "Waiting", "Cancel"]])
    rx = CONTENT_X + lw + 16
    rw = CONTENT_W - lw - 16
    c.panel(rx, TOP, rw, HEIGHT - TOP - 20, "Order ticket")
    c.field(rx + 16, TOP + 62, rw - 32, "Instrument", "BTCUSD ▾")
    half = (rw - 40) / 2
    c.rect(rx + 16, TOP + 110, half, 36, fill="#16a34a", stroke="#16a34a")
    c.text(rx + 16 + half / 2, TOP + 133, "Buy / Long", size=13, color="#ffffff", weight="bold", anchor="middle")
    c.rect(rx + 24 + half, TOP + 110, half, 36, fill="#ffffff", stroke="#dc2626")
    c.text(rx + 24 + half + half / 2, TOP + 133, "Sell / Short", size=13, color="#dc2626", weight="bold", anchor="middle")
    c.tabs(rx + 16, TOP + 158, ["Market", "Limit", "Stop-loss"], active=1)
    c.field(rx + 16, TOP + 218, half, "Size (contracts)", "10")
    c.field(rx + 24 + half, TOP + 218, half, "Limit price", "66,500")
    c.field(rx + 16, TOP + 280, half, "Stop-loss", "66,000")
    c.field(rx + 24 + half, TOP + 280, half, "Take profit", "68,000")
    c.rect(rx + 16, TOP + 330, rw - 32, 120, fill=FILL)
    c.text(rx + 28, TOP + 352, "Discipline check (live)", size=13, weight="bold")
    for i, s in enumerate(["✓ Discipline: ACTIVE · trade 3 of 4 today", "✓ Daily loss limit: ₹ 2,460 left",
                           "✓ Risk if stopped: ₹ 500 (0.5%)", "R:R 1 : 3.0"]):
        c.text(rx + 28, TOP + 376 + i * 20, s, size=12, color="#166534" if s.startswith("✓") else INK)
    c.button(rx + 16, TOP + 466, rw - 32, "Review order", primary=True, h=40)
    c.rect(rx + 16, TOP + 520, rw - 32, 96, fill="#fde8e8", stroke="#dc2626", dash=True)
    c.text(rx + 28, TOP + 544, "Tilt detector (example of a pause)", size=13, weight="bold", color="#991b1b")
    c.text(rx + 28, TOP + 566, "New entry 6 min after a loss, size up 2x.", size=12, color="#991b1b")
    c.text(rx + 28, TOP + 586, "Manual trading paused 30 min. Breathe;", size=12, color="#991b1b")
    c.text(rx + 28, TOP + 604, "the autopilot keeps managing open trades.", size=12, color="#991b1b")
    return c


def positions() -> Canvas:
    """Positions & Orders: tabs for open positions, pending orders and history."""
    c = Canvas("Positions and orders")
    c.shell("positions", "Positions & Orders")
    c.phase_badge("Phase 2")
    c.tabs(CONTENT_X, TOP, ["Positions (2)", "Open orders (2)", "Order history"], active=0)
    c.panel(CONTENT_X, TOP + 44, CONTENT_W, 200)
    c.table(CONTENT_X + 14, TOP + 58, CONTENT_W - 28,
            ["Symbol", "Side", "Size", "Entry", "Mark", "Stop now", "Plan state", "Unrealised P&L", ""],
            [["BTCUSD", "Long", "5 of 10", "66,800", "67,410", "66,830 (BE)", "Trailing", "+₹ 1,040", "Close"],
             ["XAUTUSD", "Short", "5", "3,540", "3,521", "3,600", "Open", "+₹ 410", "Close"]])
    c.text(CONTENT_X + 14, TOP + 224, "Source of truth: Delta. Reconciled every 60 s · last sync 12:04:10",
           size=12, color=MUTED, italic=True)
    c.text(CONTENT_X, TOP + 290, "Order history (preview of the third tab)", size=14, weight="bold")
    c.panel(CONTENT_X, TOP + 304, CONTENT_W, HEIGHT - TOP - 324)
    c.table(CONTENT_X + 14, TOP + 318, CONTENT_W - 28,
            ["Time", "Symbol", "Type", "Side", "Size", "Price", "Status", "From"],
            [["13:20", "BTCUSD", "Limit", "Sell", "5", "67,900", "Filled (T1)", "Autopilot #41"],
             ["12:01", "BTCUSD", "Bracket", "Buy", "10", "66,800", "Filled", "Autopilot #41"],
             ["11:40", "XAUTUSD", "Bracket", "Sell", "5", "3,540", "Filled", "Autopilot #40"],
             ["09:30", "BTCUSD", "—", "Buy", "—", "—", "Vetoed (cooldown)", "Autopilot #39"]])
    c.note(CONTENT_X + CONTENT_W - 380, HEIGHT - 110, 370,
           ["Close is always allowed (it lowers risk). 'From'", "links back to the decision that started the order."])
    return c


def ai_insights() -> Canvas:
    """AI Insights: every decision (taken and skipped) with reasoning, levels and the discipline result."""
    c = Canvas("AI insights")
    c.shell("ai", "AI Insights")
    c.phase_badge("Phase 2 · approve mode Phase 4")
    lw = 330
    c.tabs(CONTENT_X, TOP, ["All", "Taken (1)", "Skipped (2)", "Vetoed"], active=0)
    for i, (head, sub, sel) in enumerate([("BTCUSD · Long · Taken", "Conviction 72% · 1h · 12 min ago", True),
                                          ("XAUTUSD · Skipped", "No setup: range, low volume · 1 h ago", False),
                                          ("BTCUSD · Short · Skipped", "R:R 1.2 below 1.5 · 2 h ago", False),
                                          ("XAUTUSD · Long · Vetoed", "Event blackout: US CPI · 3 h ago", False)]):
        y = TOP + 44 + i * 84
        c.rect(CONTENT_X, y, lw, 72, fill=ACCENT_LIGHT if sel else "#ffffff", stroke=ACCENT if sel else LINE)
        c.text(CONTENT_X + 14, y + 26, head, size=15, weight="bold")
        c.text(CONTENT_X + 14, y + 50, sub, size=12, color=MUTED)
    rx = CONTENT_X + lw + 16
    rw = CONTENT_W - lw - 16
    c.panel(rx, TOP, rw, HEIGHT - TOP - 20, "BTCUSD · Long · 1h candle closed 12:00")
    c.text(rx + 14, TOP + 48, "Strategy v3 · regime TRENDING UP (ADX 31) · inputs: RSI/EMA/ATR, funding +0.01%, OI rising", size=12, color=MUTED)
    c.text(rx + 14, TOP + 82, "Why (from Claude)", size=13, weight="bold")
    for i, s in enumerate(["Price reclaimed EMA 50 on rising volume after a higher low at 66,200.",
                           "Open interest rising with price; funding neutral, so the long side is not crowded.",
                           "Invalidation: a close below 66,000 (prior swing low)."]):
        c.text(rx + 14, TOP + 106 + i * 22, "• " + s, size=13)
    c.text(rx + 14, TOP + 190, "Levels and size (computed by code, not by the AI)", size=13, weight="bold")
    c.table(rx + 14, TOP + 202, rw - 28, ["Entry", "Stop-loss", "T1", "T2", "T3", "R:R", "Size"],
            [["66,950", "66,000", "67,900", "68,850", "69,800", "1 : 2.0", "10 (0.5%)"]])
    c.chart(rx + 14, TOP + 276, rw - 28, 200, "Chart with entry, stop and targets drawn", candles=True)
    c.rect(rx + 14, TOP + 490, rw - 28, 40, fill="#dcfce7", stroke="#16a34a")
    c.text(rx + 26, TOP + 515, "Score 78 · trend ✓ R:R ✓ AI ✓ volume ✓ RSI ✓ funding ✓ OI ✗ event ✓ news n/a",
           size=13, color="#166534", weight="bold")
    c.text(rx + 14, TOP + 560, "Discipline ✓ ACTIVE · score ≥ 60 ✓ · feed lag 180 ms ✓ → taken 12:00:07 → Positions",
           size=13, color=ACCENT)
    c.rect(rx + 14, TOP + 576, rw - 28, 36, fill="#ffffff", dash=True)
    c.text(rx + 26, TOP + 599, "Approve-each-trade mode (optional, Phase 4): Approve and place · Reject",
           size=12, color=MUTED, italic=True)
    return c


def strategies() -> Canvas:
    """Strategies & Backtest: rule builder and backtest results."""
    c = Canvas("Strategies and backtest")
    c.shell("strategies", "Strategies & Backtest")
    c.phase_badge("Phase 3 (rule builder later)")
    lw = 260
    c.panel(CONTENT_X, TOP, lw, HEIGHT - TOP - 20, "My strategies")
    for i, s in enumerate(["Autopilot v3 (testnet)", "Rule baseline: EMA trend", "+ New version"]):
        y = TOP + 44 + i * 50
        c.rect(CONTENT_X + 14, y, lw - 28, 40, fill=ACCENT_LIGHT if i == 0 else "#ffffff",
               stroke=ACCENT if i == 0 else LINE, dash=(i == 2))
        c.text(CONTENT_X + 26, y + 25, s, size=13, color=ACCENT if i == 2 else INK)
    rx = CONTENT_X + lw + 16
    rw = CONTENT_W - lw - 16
    c.panel(rx, TOP, rw, 210, "Rule baseline: EMA trend (compared with the AI autopilot)")
    for i, s in enumerate(["WHEN  EMA(20) crosses above EMA(50)   AND   RSI(14) > 50",
                           "THEN  Buy / Long   size: 1% risk of balance",
                           "EXIT  stop-loss 1.5 × ATR(14)   take profit 3 × ATR(14)"]):
        c.rect(rx + 14, TOP + 40 + i * 44, rw - 28, 36, fill=FILL)
        c.text(rx + 26, TOP + 63 + i * 44, s, size=13)
    c.panel(rx, TOP + 226, rw, 80, "Backtest")
    c.field(rx + 14, TOP + 262, 140, "", "BTCUSD ▾")
    c.field(rx + 166, TOP + 262, 120, "", "1h ▾")
    c.field(rx + 298, TOP + 262, 260, "", "01 Jun 2026 → 30 Nov 2026")
    c.button(rx + rw - 164, TOP + 262, 150, "Run backtest", primary=True)
    tw = (rw - 3 * 12) / 4
    for i, (k, v) in enumerate([("Expectancy", "+0.31 R"), ("Win rate", "46%"), ("Max drawdown", "−7.9%"), ("Trades", "52")]):
        c.tile(rx + i * (tw + 12), TOP + 322, tw, k, v)
    c.chart(rx, TOP + 424, rw, HEIGHT - TOP - 444, "Equity curve")
    return c


def reports() -> Canvas:
    """Portfolio / Reports: P&L over time, summary stats and the trade journal."""
    c = Canvas("Portfolio and reports")
    c.shell("reports", "Portfolio / Reports")
    c.phase_badge("Phase 5")
    c.tabs(CONTENT_X, TOP, ["7 days", "30 days", "90 days", "Custom", "You vs AI (shadow)"], active=1)
    c.button(WIDTH - 24 - 140, TOP - 4, 140, "Export CSV")
    tw = (CONTENT_W - 4 * 16) / 5
    for i, (k, v) in enumerate([("Realised P&L", "+₹ 6,420"), ("Win rate", "54%"), ("Avg R:R", "1 : 1.8"),
                                ("Max drawdown", "−3.1%"), ("Go-live gate", "4 of 6 ✓")]):
        c.tile(CONTENT_X + i * (tw + 16), TOP + 44, tw, k, v)
    c.chart(CONTENT_X, TOP + 146, CONTENT_W, 230, "Cumulative P&L (daily)")
    c.panel(CONTENT_X, TOP + 392, CONTENT_W, HEIGHT - TOP - 412, "Trade journal")
    c.table(CONTENT_X + 14, TOP + 432, CONTENT_W - 28,
            ["Closed", "Symbol", "Side", "Entry → Exit", "P&L", "R", "Source", "My note"],
            [["05 Dec", "BTCUSD", "Long", "66,100 → 67,300", "+₹ 1,200", "+2.1", "Autopilot #39", "Trailed to +2.1R ✎"],
             ["04 Dec", "XAUTUSD", "Short", "3,610 → 3,640", "−₹ 150", "−1.0", "Autopilot #37", "Stopped, cooldown ✎"],
             ["03 Dec", "BTCUSD", "Long", "65,400 → 66,000", "+₹ 600", "+1.5", "Autopilot #35", "Add note ✎"]])
    return c


def settings() -> Canvas:
    """Settings: tabbed; shows the Discipline tab with delayed loosening, and the exchange connection."""
    c = Canvas("Settings")
    c.shell("settings", "Settings")
    c.phase_badge("Phase 2 (exchange keys per user Phase 4)")
    c.tabs(CONTENT_X, TOP, ["Discipline", "Event calendar", "Exchange connections", "Notifications", "Profile",
                            "Security"], active=0)
    half = (CONTENT_W - 16) / 2
    y = TOP + 48
    c.panel(CONTENT_X, y, half, 528, "Discipline limits")
    c.field(CONTENT_X + 16, y + 66, half - 32, "Trading mode", "Autopilot (testnet) ▾")
    c.field(CONTENT_X + 16, y + 128, (half - 44) / 2, "Daily loss limit (% equity)", "3.0")
    c.field(CONTENT_X + 28 + (half - 44) / 2, y + 128, (half - 44) / 2, "Max trades per day", "4")
    c.field(CONTENT_X + 16, y + 190, (half - 44) / 2, "Risk per trade (%, max 1)", "0.5")
    c.field(CONTENT_X + 28 + (half - 44) / 2, y + 190, (half - 44) / 2, "Max open positions", "2")
    c.field(CONTENT_X + 16, y + 252, (half - 44) / 2, "Cooldown after losses in a row", "2 → 60 min")
    c.field(CONTENT_X + 28 + (half - 44) / 2, y + 252, (half - 44) / 2, "Event blackout (min)", "30 / 30")
    c.field(CONTENT_X + 16, y + 314, (half - 44) / 2, "Minimum checklist score (2b)", "60")
    c.field(CONTENT_X + 28 + (half - 44) / 2, y + 314, (half - 44) / 2, "Sleep mode (Phase 4)", "23:30 → 07:00 IST")
    c.text(CONTENT_X + 16, y + 378, "Always on: no size increase after a loss · stop on the exchange · latency watchdog",
           size=12, color=MUTED)
    c.button(CONTENT_X + 16, y + 398, 120, "Save", primary=True)
    c.rect(CONTENT_X + 16, y + 446, half - 32, 66, fill=NOTE_FILL, stroke=NOTE_LINE)
    c.text(CONTENT_X + 28, y + 470, "Pending: daily loss limit 3% → 4% (looser)", size=13, weight="bold", color="#5c4a00")
    c.text(CONTENT_X + 28, y + 492, "Applies at the next reset, 00:00 IST · Cancel", size=12, color="#5c4a00")
    rx = CONTENT_X + half + 16
    c.panel(rx, y, half, 528, "Today")
    c.text(rx + 16, y + 56, "State: ACTIVE", size=16, weight="bold", color="#166534")
    for i, (k, v) in enumerate([("Loss limit used", "18% of 3%"), ("Trades", "2 of 4"), ("Losses in a row", "1 of 2"),
                                ("Next high-impact event", "US CPI 19:00 IST"), ("Feed lag (p95, 10 s)", "180 ms"),
                                ("Daily reset", "00:00 IST")]):
        c.text(rx + 16, y + 96 + i * 30, k, size=13, color=MUTED)
        c.text(rx + half - 16, y + 96 + i * 30, v, size=13, anchor="end")
    c.note(rx + 16, y + 300, half - 32, ["Tighten now, loosen tomorrow: a stricter limit",
                                          "applies at once; a looser one waits for the",
                                          "next daily reset. There is no override button.",
                                          "Every change is logged."])
    c.note(CONTENT_X, y + 544, CONTENT_W, [
        "Other tabs: Event calendar (admin adds high-impact events; automatic feed Phase 3) · Exchange connections",
        "(Phase 2 uses the testnet key in .env; per-user encrypted keys Phase 4) · Notifications (Telegram, Phase 4)."])
    return c


def autopilot() -> Canvas:
    """Autopilot: status, discipline meters, kill switch, managed trades and the decision feed."""
    c = Canvas("Autopilot")
    c.shell("autopilot", "Autopilot")
    c.phase_badge("Phase 2")
    tw = (CONTENT_W - 4 * 16) / 5
    for i, (label, value, sub) in enumerate([
        ("Mode", "AUTOPILOT", "Testnet · strategy v3"),
        ("Discipline state", "ACTIVE", "Feed lag 180 ms · reset 00:00"),
        ("Today's P&L", "+₹ 1,250", "+1.25%"),
        ("Loss limit used", "18%", "of 3% (₹ 3,000)"),
        ("Trades today", "2 of 4", "Losses in a row: 1 of 2"),
    ]):
        c.tile(CONTENT_X + i * (tw + 16), TOP, tw, label, value, sub)
    y = TOP + 106
    c.panel(CONTENT_X, y, CONTENT_W, 190, "Managed trades")
    c.table(CONTENT_X + 14, y + 40, CONTENT_W - 28,
            ["Symbol", "Side", "Entry", "Stop now", "Plan state", "Next step", "Unrealised", ""],
            [["BTCUSD", "Long", "66,800", "66,830 (break-even)", "Trailing", "Trail 1.5 × ATR", "+₹ 1,040", "Close"],
             ["XAUTUSD", "Short", "3,540", "3,600", "Open", "T1 3,480: half", "+₹ 410", "Close"]])
    y += 206
    lw = CONTENT_W * 0.64
    c.panel(CONTENT_X, y, lw, HEIGHT - y - 20, "Decision feed (every candle close)")
    for i, (t, s, col) in enumerate([
        ("12:00", "BTCUSD long TAKEN · score 78 · R:R 2.0 · size 10 (0.5%)", "#166534"),
        ("11:00", "XAUTUSD SKIPPED · regime CHAOTIC (ATR 97th percentile)", MUTED),
        ("10:00", "BTCUSD SKIPPED · R:R 1.2 below 1.5", MUTED),
        ("09:00", "XAUTUSD VETOED · event blackout: US CPI 09:30", "#b45309"),
        ("08:00", "BTCUSD VETOED · cooldown after 2 losses (until 08:40)", "#b45309"),
    ]):
        c.text(CONTENT_X + 14, y + 66 + i * 34, t, size=13, color=MUTED)
        c.text(CONTENT_X + 70, y + 66 + i * 34, s, size=13, color=col)
    rx = CONTENT_X + lw + 16
    rw = CONTENT_W - lw - 16
    c.panel(rx, y, rw, HEIGHT - y - 20, "Controls")
    c.button(rx + 16, y + 44, rw - 32, "Mode: Off · Signals only · Autopilot ▾")
    c.rect(rx + 16, y + 92, rw - 32, 44, fill="#dc2626", stroke="#dc2626", rx=6)
    c.text(rx + rw / 2, y + 120, "■ Kill switch: stop and close all", size=14, color="#ffffff", weight="bold",
           anchor="middle")
    c.note(rx + 16, y + 152, rw - 32, ["Kill switch: cancel orders, close", "positions, lock until 00:00 IST.",
                                        "Resuming also waits for the reset."])
    return c


def debrief() -> Canvas:
    """Daily debrief: the evening AI summary of what the autopilot did, why, and what it noticed."""
    c = Canvas("Daily debrief")
    c.shell("autopilot", "Autopilot › Daily debrief")
    c.phase_badge("Phase 3 (Telegram Phase 4)")
    c.tabs(CONTENT_X, TOP, ["Sun 06 Dec", "Mon 07 Dec", "Today"], active=1)
    tw = (CONTENT_W - 4 * 16) / 5
    for i, (k, v, sub) in enumerate([("Day P&L", "+₹ 840", "+0.84%"), ("Taken", "2", "1 win · 1 loss"),
                                     ("Skipped / vetoed", "9 / 2", "4 chaotic, 3 no setup"),
                                     ("Regime", "Trend → range", "BTCUSD at 15:00"), ("Discipline", "No trips", "loss limit 22% used")]):
        c.tile(CONTENT_X + i * (tw + 16), TOP + 44, tw, k, v, sub)
    y = TOP + 150
    lw = CONTENT_W * 0.62
    c.panel(CONTENT_X, y, lw, HEIGHT - y - 20, "What happened and why (written by Claude from stored facts)")
    for i, line in enumerate([
        "• BTCUSD long at 10:00 in a clean uptrend reached T1, then trailed out at +1.8R.",
        "• XAUTUSD short at 13:00 was stopped (−1R) when US data moved gold sharply;",
        "  the blackout window ended 30 min before the spike.",
        "• From 15:00 BTCUSD went sideways; the regime switched to RANGING and",
        "  three setups were skipped for R:R below 1.5.",
        "• Four XAUTUSD candles were CHAOTIC (ATR above the 95th percentile): stayed out.",
    ]):
        indent = 12 if line.startswith("  ") else 0  # SVG collapses leading spaces; indent continuation lines
        c.text(CONTENT_X + 14 + indent, y + 64 + i * 26, line.strip(), size=13)
    c.note(CONTENT_X + 14, y + 240, lw - 28, ["Every number comes from the journal, not from the AI.",
                                               "Sections: what happened · why · observations."])
    rx = CONTENT_X + lw + 16
    rw = CONTENT_W - lw - 16
    c.panel(rx, y, rw, HEIGHT - y - 20, "Observations (proposals only)")
    for i, line in enumerate(["Gold losses cluster within 1 h of US", "data. Proposal: widen blackout to 60 min.",
                              "", "Skipped range setups would have won", "4 of 6 this week. Proposal: test the",
                              "mean-reversion playbook (Phase 3)."]):
        c.text(rx + 14, y + 64 + i * 22, line, size=13)
    c.button(rx + 14, y + 210, rw - 28, "Send proposal to backtest")
    c.note(rx + 14, y + 260, rw - 28, ["Nothing changes by itself: a proposal", "becomes a new strategy version that",
                                        "must pass backtest and paper trading."])
    return c


def panic_phone() -> Canvas:
    """Phone panic button (Phase 4): the phone-first /panic page and the Telegram /panic command."""
    c = Canvas("Panic button on the phone")
    c.rect(0, 0, WIDTH, HEIGHT, fill=FILL, stroke=FILL, rx=0)
    c.text(40, 50, "Panic button: one tap from the phone (Phase 4)", size=22, weight="bold")
    c.phase_badge("Phase 4 (web kill switch Phase 2b)")
    # Phone 1: /panic page (PWA)
    px, pw, ph = 80, 320, 640
    c.rect(px, 110, pw, ph, fill="#ffffff", stroke=INK, rx=36, width=2)
    c.text(px + pw / 2, 150, "TradePilot · /panic", size=14, color=MUTED, anchor="middle")
    c.rect(px + 24, 170, pw - 48, 26, fill="#2d6aa3", stroke="#2d6aa3", rx=13)
    c.text(px + pw / 2, 188, "TESTNET · AUTOPILOT ON", size=12, color="#ffffff", weight="bold", anchor="middle")
    for i, (k, v) in enumerate([("Open positions", "2"), ("Open orders", "3"), ("Unrealised P&L", "+₹ 1,450"),
                                ("At risk if stops hit", "₹ 980")]):
        c.text(px + 28, 236 + i * 30, k, size=14, color=MUTED)
        c.text(px + pw - 28, 236 + i * 30, v, size=14, anchor="end")
    c.rect(px + 40, 380, pw - 80, pw - 80, fill="#dc2626", stroke="#991b1b", rx=120, width=3)
    c.text(px + pw / 2, 500, "PANIC", size=34, color="#ffffff", weight="bold", anchor="middle")
    c.text(px + pw / 2, 530, "close all · stop autopilot", size=13, color="#ffffff", anchor="middle")
    c.text(px + pw / 2, 660, "Tap, then hold 2 s to confirm", size=13, color=MUTED, anchor="middle")
    c.text(px + pw / 2, 686, "Locks trading until 00:00 IST", size=13, color=MUTED, anchor="middle")
    # Phone 2: Telegram
    tx = 480
    c.rect(tx, 110, pw, ph, fill="#ffffff", stroke=INK, rx=36, width=2)
    c.text(tx + pw / 2, 150, "Telegram · TradePilot bot", size=14, color=MUTED, anchor="middle")
    c.rect(tx + pw - 128, 180, 100, 34, fill=ACCENT_LIGHT, stroke=ACCENT, rx=14)
    c.text(tx + pw - 78, 202, "/panic", size=14, color=ACCENT, weight="bold", anchor="middle")
    c.rect(tx + 24, 232, pw - 80, 120, fill=FILL, stroke=LINE, rx=14)
    for i, line in enumerate(["Close 2 positions, cancel 3", "orders and stop the autopilot", "until 00:00 IST?"]):
        c.text(tx + 40, 262 + i * 24, line, size=14)
    c.rect(tx + 24, 362, pw - 80, 40, fill="#dc2626", stroke="#dc2626", rx=10)
    c.text(tx + 24 + (pw - 80) / 2, 388, "Yes, close everything", size=14, color="#ffffff", weight="bold", anchor="middle")
    c.text(tx + 40, 422, "Button expires in 60 s", size=12, color=MUTED)
    c.rect(tx + 24, 446, pw - 80, 120, fill=FILL, stroke=LINE, rx=14)
    for i, line in enumerate(["Done in 2.4 s:", "✓ 3 orders cancelled", "✓ 2 positions closed", "Autopilot KILLED until 00:00"]):
        c.text(tx + 40, 474 + i * 22, line, size=14, color="#166534" if i else INK)
    # Notes
    nx = 880
    c.note(nx, 120, 360, ["Same idempotent endpoint as the web kill", "switch: POST /api/v1/autopilot/kill.",
                           "Pressing twice is safe."])
    c.note(nx, 210, 360, ["Phone page: installable to the home screen", "(PWA), needs a signed-in session, shows",
                           "exposure first so the tap is informed."])
    c.note(nx, 300, 360, ["Telegram: only the linked chat and user id", "are accepted. The reply lists what was",
                           "cancelled and closed, or what failed."])
    c.note(nx, 390, 360, ["Sleep mode alerts (Phase 4) end with a", "'/panic' hint, so the button is one tap", "away when something unusual happens."])
    return c


def what_if() -> Canvas:
    """Weekly what-if report (Phase 3): recorded decisions replayed under other rules."""
    c = Canvas("What if report")
    c.shell("strategies", "Strategies & Backtest › What if")
    c.phase_badge("Phase 3 (Telegram Phase 4)")
    c.tabs(CONTENT_X, TOP, ["Backtest", "What if (weekly)", "Versions"], active=1)
    c.text(CONTENT_X, TOP + 66, "Week 30 Nov → 06 Dec · 31 decisions with a plan replayed · 9 AI NO_TRADE not replayable",
           size=13, color=MUTED)
    tw = (CONTENT_W - 3 * 16) / 4
    for i, (k, v, sub) in enumerate([("Actual (autopilot)", "+1.9 R", "6 trades · DD −1.2 R"),
                                     ("Every signal", "−0.8 R", "17 trades · DD −4.1 R"),
                                     ("High score only (≥ 75)", "+2.6 R", "4 trades · DD −0.9 R"),
                                     ("None", "0 R", "0 trades")]):
        c.tile(CONTENT_X + i * (tw + 16), TOP + 82, tw, k, v, sub)
    lw = CONTENT_W * 0.62
    c.chart(CONTENT_X, TOP + 186, lw, 290, "Equity curves: actual · every signal · high score · none")
    rx = CONTENT_X + lw + 16
    rw = CONTENT_W - lw - 16
    c.panel(rx, TOP + 186, rw, 290, "Minimum score sweep")
    c.table(rx + 14, TOP + 226, rw - 28, ["Min score", "Trades", "Result", "DD"],
            [["50", "12", "+0.4 R", "−2.6 R"], ["60 (now)", "6", "+1.9 R", "−1.2 R"],
             ["70", "5", "+2.3 R", "−1.0 R"], ["80", "2", "+1.1 R", "−0.5 R"]])
    c.panel(CONTENT_X, TOP + 492, CONTENT_W, HEIGHT - TOP - 512, "Findings (proposals only)")
    c.text(CONTENT_X + 14, TOP + 536, "• A minimum score of 70 beat 60 in 5 of the last 8 weeks. Proposal: test min score 70 "
           "as strategy v4.", size=13)
    c.text(CONTENT_X + 14, TOP + 562, "• Every signal lost money: the discipline layer and score filter earned their keep "
           "this week.", size=13)
    c.button(WIDTH - 24 - 240, HEIGHT - 76, 216, "Send proposal to backtest")
    return c


PAGES = {
    "01-login": login,
    "02-dashboard": dashboard,
    "03-markets": markets,
    "04-instrument-detail": instrument,
    "05-trade": trade,
    "06-positions-orders": positions,
    "07-ai-insights": ai_insights,
    "08-strategies-backtest": strategies,
    "09-reports": reports,
    "10-settings": settings,
    "11-autopilot": autopilot,
    "12-daily-debrief": debrief,
    "13-panic-phone": panic_phone,
    "14-what-if": what_if,
}


def main() -> None:
    """Writes every wireframe to docs/design/wireframes/."""
    logging.basicConfig(level=logging.INFO, format="%(message)s")
    out = Path(__file__).resolve().parent.parent / "wireframes"
    out.mkdir(exist_ok=True)
    for name, draw in PAGES.items():
        draw().save(out / f"{name}.svg")


if __name__ == "__main__":
    main()
