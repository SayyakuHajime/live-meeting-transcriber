// lmt-overlay: the whole transcriber as one native floating window.
// Dark slate surface, always on top (Wayland layer-shell), draggable, resizable, with its own Start/Stop.
// It talks to the Python backend over /ws (live events) and HTTP (/api/toggle).
mod tokens;

use std::borrow::Cow;
use std::collections::{HashMap, VecDeque};
use std::path::PathBuf;

use iced::futures::{SinkExt, StreamExt};
use iced::font::Weight;
use iced::widget::scrollable::{Direction, Scrollbar};
use iced::widget::span;
use iced::widget::text::{LineHeight, Span};
use iced::widget::{button, column, container, mouse_area, rich_text, row, scrollable, slider, stack, svg, text, Space};
use iced::{gradient, mouse, Background, Border, Color, Element, Font, Length, Padding, Point, Radians, Subscription, Task, Theme};
use iced_layershell::application;
use iced_layershell::reexport::{Anchor, KeyboardInteractivity, Layer};
use iced_layershell::settings::{LayerShellSettings, Settings, StartMode};
use iced_layershell::to_layer_message;
use serde_json::{json, Value};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio_tungstenite::tungstenite::Message as WsMessage;
use tokens::*;

const MIN_W: u32 = 300;
const MIN_H: u32 = 200;

// ───────────── config ─────────────
#[derive(Clone)]
struct Args {
    url: String,
    pause: f64,
}

fn args() -> &'static Args {
    static A: std::sync::OnceLock<Args> = std::sync::OnceLock::new();
    A.get_or_init(|| {
        let mut a = Args { url: "ws://127.0.0.1:8700/ws".into(), pause: 2.0 };
        let mut it = std::env::args().skip(1);
        while let Some(k) = it.next() {
            match k.as_str() {
                "--url" => a.url = it.next().unwrap_or(a.url.clone()),
                "--pause" => a.pause = it.next().and_then(|v| v.parse().ok()).unwrap_or(a.pause),
                "-h" | "--help" => {
                    println!("lmt-overlay [--url ws://127.0.0.1:8700/ws] [--pause 2.0]\n  --pause: seconds of silence that start a new line for the same speaker\nWindow position, size, opacity and text size are saved in ~/.config/lmt-overlay/config.json");
                    std::process::exit(0);
                }
                _ => {}
            }
        }
        a
    })
}

/// "ws://127.0.0.1:8700/ws" -> "127.0.0.1:8700"
fn host_port() -> &'static str {
    args().url.trim_start_matches("ws://").trim_start_matches("wss://").split('/').next().unwrap_or("127.0.0.1:8700")
}

fn debug_enabled() -> bool {
    static D: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
    *D.get_or_init(|| std::env::var_os("LMT_DEBUG").is_some())
}

fn assign_str(dst: &mut String, src: &str) {
    if dst != src {
        dst.clear();
        dst.push_str(src);
    }
}

fn upsert_str(map: &mut HashMap<String, String>, key: &str, val: &str) -> bool {
    if let Some(existing) = map.get_mut(key) {
        if existing == val {
            return false;
        }
        existing.clear();
        existing.push_str(val);
        true
    } else {
        map.insert(key.to_string(), val.to_string());
        true
    }
}

#[derive(Clone, Copy)]
struct Saved {
    left: i32,
    top: i32,
    w: u32,
    h: u32,
    opacity: f32,
    font: f32,
    romaji: bool,
}

impl Default for Saved {
    fn default() -> Self {
        Saved { left: 120, top: 120, w: 520, h: 400, opacity: 0.94, font: TYPE_BODY, romaji: true }
    }
}

fn config_path() -> PathBuf {
    let base = std::env::var_os("XDG_CONFIG_HOME").map(PathBuf::from).unwrap_or_else(|| PathBuf::from(std::env::var("HOME").unwrap_or_default()).join(".config"));
    base.join("lmt-overlay/config.json")
}

fn load_saved() -> Saved {
    let mut s = Saved::default();
    if let Ok(t) = std::fs::read_to_string(config_path()) {
        if let Ok(v) = serde_json::from_str::<Value>(&t) {
            s.left = v["left"].as_i64().unwrap_or(s.left as i64) as i32;
            s.top = v["top"].as_i64().unwrap_or(s.top as i64) as i32;
            s.w = (v["w"].as_u64().unwrap_or(s.w as u64) as u32).max(MIN_W);
            s.h = (v["h"].as_u64().unwrap_or(s.h as u64) as u32).max(MIN_H);
            s.opacity = (v["opacity"].as_f64().unwrap_or(s.opacity as f64) as f32).clamp(0.2, 1.0);
            s.font = (v["font"].as_f64().unwrap_or(s.font as f64) as f32).clamp(11.0, 40.0);
            s.romaji = v["romaji"].as_bool().unwrap_or(s.romaji);
        }
    }
    s
}

fn save(s: &Saved) {
    let p = config_path();
    if let Some(d) = p.parent() {
        let _ = std::fs::create_dir_all(d);
    }
    let _ = std::fs::write(p, json!({"left": s.left, "top": s.top, "w": s.w, "h": s.h, "opacity": s.opacity, "font": s.font, "romaji": s.romaji}).to_string());
}

/// Layer-shell margin tuple for an Anchor::Top|Left window. Order: (top, right, bottom, left).
fn margin(s: &Saved) -> (i32, i32, i32, i32) {
    (s.top, 0, 0, s.left)
}

// ───────────── messages & state ─────────────
#[derive(Debug, Clone)]
enum Event {
    Connected(bool),
    Server(Value),
}

/// Which header popover is open.
#[derive(Debug, Clone, Copy, PartialEq)]
enum Pop {
    Font,
    Glass,
}

#[derive(Debug, Clone, Copy, PartialEq)]
enum Drag {
    Move,
    Resize,
}

#[to_layer_message]
#[derive(Debug, Clone)]
enum Message {
    Ws(Event),
    Cursor(Point),
    Press(Drag),
    Release,
    Settle,
    Toggle,
    Toggled(Result<String, String>),
    OpacitySet(f32),
    FontSet(f32),
    TogglePop(Pop),
    Tick,
    Scrolled(f32),
    JumpLive,
    ToggleRomaji,
    Copy,
    Copied(Result<(), String>),
    Settings,
    Quit,
    QuitExpired,
}

/// One finished line inside a turn: its text, language and furigana pieces ([surface, reading]).
#[derive(Clone)]
struct Run {
    text: String,
    lang: String,
    ruby: Vec<(String, String)>,
}

#[derive(Clone)]
struct Turn {
    speaker: String,
    text: String,
    /// (text, language) pieces, so each language gets its own colour.
    runs: Vec<Run>,
    has_ruby: bool,
    romaji: String,
    end: f64,
}

#[derive(Default)]
struct App {
    saved: Saved,
    connected: bool,
    recording: bool,
    engine: String,
    detail: String,
    names: HashMap<String, String>,
    turns: VecDeque<Turn>,
    romaji_turns: usize,
    partial: HashMap<String, String>,
    last_sys: String,
    lag: f64,
    elapsed: f64,
    mic: f64,
    sys: f64,
    note: String,
    quit_armed: bool,
    cursor: Point,
    drag: Option<Drag>,
    grab: Point,
    grab_set: bool,
    settle: bool,
    last_move: Option<std::time::Instant>,
    /// Blink phase for the record dot and the live caret.
    pulse: bool,
    pop: Option<Pop>,
    /// Transcript as it was when the reader scrolled up. While set, new lines are held back so the view stays put.
    frozen: Option<Frozen>,
    copied_until: Option<std::time::Instant>,
}

#[derive(Clone)]
struct Frozen {
    turns: VecDeque<Turn>,
    partial: HashMap<String, String>,
}

impl App {
    fn new() -> Self {
        App { saved: load_saved(), engine: "stopped".into(), ..Default::default() }
    }

    /// Append a finished line. Same speaker AND a short pause -> same paragraph; a longer silence starts a new one.
    fn push(&mut self, speaker: &str, text: &str, lang: &str, ruby: Vec<(String, String)>, romaji: &str, start: f64, end: f64) {
        let gap = args().pause;
        let has_ruby = !ruby.is_empty();
        match self.turns.back_mut() {
            Some(t) if t.speaker == speaker && start - t.end <= gap => {
                let tight = t.text.chars().last().is_some_and(is_cjk) || text.chars().next().is_some_and(is_cjk);
                join_text(&mut t.text, text);
                let run_text = if tight {
                    text.to_string()
                } else {
                    let mut s = String::with_capacity(text.len() + 1);
                    s.push(' ');
                    s.push_str(text);
                    s
                };
                t.runs.push(Run { text: run_text, lang: lang.to_string(), ruby });
                if has_ruby {
                    t.has_ruby = true;
                }
                if !romaji.is_empty() {
                    if t.romaji.is_empty() {
                        self.romaji_turns += 1;
                    } else {
                        t.romaji.push(' ');
                    }
                    t.romaji.push_str(romaji);
                }
                t.end = end;
            }
            _ => {
                if !romaji.is_empty() {
                    self.romaji_turns += 1;
                }
                self.turns.push_back(Turn {
                    speaker: speaker.to_string(),
                    text: text.to_string(),
                    runs: vec![Run { text: text.to_string(), lang: lang.to_string(), ruby }],
                    has_ruby,
                    romaji: romaji.to_string(),
                    end,
                });
            }
        }
        if self.turns.len() > 200 {
            if let Some(old) = self.turns.pop_front() {
                if !old.romaji.is_empty() {
                    self.romaji_turns = self.romaji_turns.saturating_sub(1);
                }
            }
        }
        if speaker != "you" {
            assign_str(&mut self.last_sys, speaker);
        }
    }

    fn names_from(&mut self, speakers: &Value) {
        if let Some(arr) = speakers.as_array() {
            for s in arr {
                if let (Some(k), Some(n)) = (s["key"].as_str(), s["name"].as_str()) {
                    upsert_str(&mut self.names, k, n);
                }
            }
        }
    }

    fn load_session(&mut self, sess: &Value) {
        self.turns.clear();
        self.romaji_turns = 0;
        if let Some(o) = sess["names"].as_object() {
            for (k, v) in o {
                if let Some(n) = v.as_str() {
                    upsert_str(&mut self.names, k, n);
                }
            }
        }
        for s in sess["segments"].as_array().into_iter().flatten() {
            if let (Some(sp), Some(tx)) = (s["speaker"].as_str(), s["text"].as_str()) {
                self.push(sp, tx, s["lang"].as_str().unwrap_or(""), ruby_of(s), s["romaji"].as_str().unwrap_or(""), s["start"].as_f64().unwrap_or(0.0), s["end"].as_f64().unwrap_or(0.0));
            }
        }
    }

    fn apply(&mut self, m: &Value) {
        match m["type"].as_str().unwrap_or("") {
            "state" => {
                assign_str(&mut self.engine, m["engine"]["status"].as_str().unwrap_or("stopped"));
                assign_str(&mut self.detail, m["engine"]["detail"].as_str().unwrap_or(""));
                self.recording = m["recording"].as_bool().unwrap_or(false);
                if m["session"].is_object() {
                    self.load_session(&m["session"]);
                }
            }
            "recording" => {
                self.recording = m["recording"].as_bool().unwrap_or(false);
                self.partial.clear();
                if m["session"].is_object() {
                    self.load_session(&m["session"]);
                }
            }
            "partial" => {
                upsert_str(&mut self.partial, m["channel"].as_str().unwrap_or("sys"), m["text"].as_str().unwrap_or(""));
            }
            "final" => {
                self.names_from(&m["speakers"]);
                for s in m["segments"].as_array().into_iter().flatten() {
                    if let (Some(sp), Some(tx)) = (s["speaker"].as_str(), s["text"].as_str()) {
                        self.push(sp, tx, s["lang"].as_str().unwrap_or(""), ruby_of(s), s["romaji"].as_str().unwrap_or(""), s["start"].as_f64().unwrap_or(0.0), s["end"].as_f64().unwrap_or(0.0));
                    }
                }
            }
            "speakers" => self.names_from(&m["speakers"]),
            "levels" => {
                self.lag = m["lag"].as_f64().unwrap_or(0.0);
                self.elapsed = m["elapsed"].as_f64().unwrap_or(0.0);
                self.mic = m["mic"].as_f64().unwrap_or(0.0);
                self.sys = m["sys"].as_f64().unwrap_or(0.0);
            }
            "error" | "warn" => assign_str(&mut self.note, m["message"].as_str().unwrap_or("")),
            _ => {}
        }
    }

    fn name<'a>(&'a self, key: &str) -> Cow<'a, str> {
        if let Some(n) = self.names.get(key) {
            return Cow::Borrowed(n.as_str());
        }
        match key {
            "you" => Cow::Borrowed("You"),
            "others" => Cow::Borrowed("Others"),
            k => Cow::Owned(format!("Speaker {}", k.split(':').nth(1).unwrap_or("?"))),
        }
    }
}

// ───────────── helpers ─────────────
/// Text colour per spoken language: Indonesian off-white, Japanese rose, English sky.
fn lang_color(lang: &str) -> Color {
    // Soft enough to read as body text; the brief asks for no saturated blue.
    match lang {
        "ja" => LANG_JA,
        "en" => LANG_EN,
        _ => INK,
    }
}

fn ruby_of(seg: &Value) -> Vec<(String, String)> {
    seg["ruby"].as_array().into_iter().flatten()
        .filter_map(|p| Some((p[0].as_str()?.to_string(), p[1].as_str().unwrap_or("").to_string())))
        .collect()
}

/// Turn body: coloured text, or (when it has kanji) furigana cells above each piece, wrapping like text.
fn turn_body<'a>(t: &'a Turn, f: f32) -> Element<'a, Message> {
    if !t.has_ruby {
        return rich_text(t.runs.iter().map(|r| span(r.text.as_str()).color(lang_color(&r.lang))).collect::<Vec<Span<'a, ()>>>()).size(f).into();
    }
    let cell = |top: &'a str, base: &'a str, c: Color| -> Element<'a, Message> {
        column![text(if top.is_empty() { " " } else { top }).size(f * 0.5).color(Color { a: 0.85, ..c }), text(base).size(f).color(c)].align_x(iced::Alignment::Center).into()
    };
    let cap = t.runs.iter().map(|r| if r.ruby.is_empty() { 4 } else { r.ruby.len() + 1 }).sum();
    let mut cells: Vec<Element<'a, Message>> = Vec::with_capacity(cap);
    for r in &t.runs {
        let c = lang_color(&r.lang);
        if r.ruby.is_empty() {
            for w in r.text.split_inclusive(' ') {
                cells.push(cell("", w, c));
            }
        } else {
            if r.text.starts_with(' ') {
                cells.push(cell("", " ", c)); // the space between the previous run and this one
            }
            for (surf, rd) in &r.ruby {
                cells.push(cell(rd.as_str(), surf.as_str(), c));
            }
        }
    }
    row(cells).wrap().vertical_spacing(2.0).into()
}

fn speaker_color(key: &str) -> Color {
    let hex = match key {
        "you" => return SPEAKER_YOU,
        "others" => return SPEAKER_OTHERS,
        k => SPEAKER_PALETTE[(k.split(':').nth(1).and_then(|x| x.parse::<usize>().ok()).unwrap_or(1).max(1) - 1) % SPEAKER_PALETTE.len()],
    };
    Color::from_rgb8((hex >> 16) as u8, (hex >> 8) as u8, hex as u8)
}

fn is_cjk(c: char) -> bool {
    matches!(c, '\u{3040}'..='\u{30ff}' | '\u{3400}'..='\u{9fff}' | '\u{3000}'..='\u{303f}' | '\u{ff00}'..='\u{ffef}')
}

/// No space between Japanese phrases; a space otherwise.
fn join_text(a: &mut String, b: &str) {
    let tight = a.chars().last().is_some_and(is_cjk) || b.chars().next().is_some_and(is_cjk);
    if !tight {
        a.push(' ');
    }
    a.push_str(b);
}

// Colours, radii and alphas come from design/tokens.json (generated into tokens.rs).
const SCROLL_ID: &str = "transcript";

fn tint(c: Color, a: f32) -> Color {
    Color { a, ..c }
}

const MEDIUM: Font = Font { weight: Weight::Medium, ..Font::DEFAULT };

// Icons are inline SVG (stroke 2, 24 px box) tinted at draw time.
fn icon_svg(body: &str) -> svg::Handle {
    svg::Handle::from_memory(format!(
        r##"<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">{body}</svg>"##
    ).into_bytes())
}

#[derive(Clone, Copy)]
enum Icon {
    Copy,
    Settings,
    Glass,
    Close,
    Stop,
    Play,
    Down,
    Grip,
}

fn icon<'a>(kind: Icon, size: f32, color: Color) -> Element<'a, Message> {
    static H: std::sync::OnceLock<[svg::Handle; 8]> = std::sync::OnceLock::new();
    let hs = H.get_or_init(|| {
        [
            icon_svg(r#"<rect x="9" y="9" width="11" height="11" rx="2"/><path d="M5 15V6a2 2 0 0 1 2-2h9"/>"#),
            icon_svg(r#"<path d="M4 7h10M18 7h2M4 17h2M10 17h10"/><circle cx="16" cy="7" r="2"/><circle cx="8" cy="17" r="2"/>"#),
            icon_svg(r##"<circle cx="12" cy="12" r="8"/><path d="M12 4a8 8 0 0 1 0 16z" fill="#fff"/>"##),
            icon_svg(r#"<path d="M6 6l12 12M18 6L6 18"/>"#),
            icon_svg(r##"<rect x="6" y="6" width="12" height="12" rx="3" fill="#fff" stroke="none"/>"##),
            icon_svg(r##"<path d="M8 5.5v13l10.5-6.5z" fill="#fff"/>"##),
            icon_svg(r#"<path d="M12 5v14M6 13l6 6 6-6"/>"#),
            icon_svg(r#"<path d="M21 5L5 21M21 11L11 21M21 17L17 21" stroke-width="2"/>"#),
        ]
    });
    svg(hs[kind as usize].clone()).width(size).height(size).style(move |_, _| svg::Style { color: Some(color) }).into()
}

fn ghost_style(fg: Color) -> impl Fn(&Theme, button::Status) -> button::Style {
    move |_, status| {
        let hover = matches!(status, button::Status::Hovered | button::Status::Pressed);
        button::Style {
            background: Some(Color::from_rgba(1.0, 1.0, 1.0, if hover { ALPHA_GHOST_HOVER } else { 0.0 }).into()),
            text_color: if hover { INK } else { fg },
            border: Border { radius: 8.0.into(), ..Default::default() },
            ..Default::default()
        }
    }
}

fn pill_style(bg: Color, fg: Color) -> impl Fn(&Theme, button::Status) -> button::Style {
    move |_, status| {
        let hover = matches!(status, button::Status::Hovered | button::Status::Pressed);
        button::Style {
            background: Some(Color { a: (bg.a + if hover { 0.10 } else { 0.0 }).min(1.0), ..bg }.into()),
            text_color: fg,
            border: Border { radius: 999.0.into(), ..Default::default() },
            ..Default::default()
        }
    }
}

/// Icon button for the header (28 px target).
fn icon_btn<'a>(kind: Icon, color: Color, msg: Message) -> Element<'a, Message> {
    button(container(icon(kind, 16.0, color)).center_x(Length::Fill).center_y(Length::Fill)).width(28).height(28).padding(0).style(ghost_style(color)).on_press(msg).into()
}

/// Ghost button: icon plus label (label dropped in a micro window).
fn ghost_btn<'a>(kind: Icon, label: &'a str, compact: bool, msg: Message) -> Element<'a, Message> {
    let content: Element<'a, Message> = if compact {
        icon(kind, 16.0, MUTED)
    } else {
        row![icon(kind, 15.0, MUTED), text(label).size(13)].spacing(6).align_y(iced::Alignment::Center).into()
    };
    button(content).padding(if compact { [6, 8] } else { [6, 10] }).style(ghost_style(MUTED)).on_press(msg).into()
}

fn speaker_header<'a>(app: &'a App, key: &str) -> Element<'a, Message> {
    let c = speaker_color(key);
    row![
        container(Space::new()).width(8).height(8).style(move |_| container::Style { background: Some(c.into()), border: Border { radius: 4.0.into(), ..Default::default() }, ..Default::default() }),
        text(app.name(key)).size(12).font(MEDIUM).color(MUTED),
    ]
    .spacing(6)
    .align_y(iced::Alignment::Center)
    .into()
}

async fn copy_text(text: String) -> Result<(), String> {
    use tokio::process::Command;
    let mut child = Command::new("wl-copy")
        .stdin(std::process::Stdio::piped())
        .spawn()
        .map_err(|_| "Install wl-clipboard to copy".to_string())?;
    if let Some(mut stdin) = child.stdin.take() {
        stdin.write_all(text.as_bytes()).await.map_err(|e| e.to_string())?;
    }
    child.wait().await.map(|_| ()).map_err(|e| e.to_string())
}

async fn http_post(path: &'static str) -> Result<String, String> {
    let mut s = tokio::net::TcpStream::connect(host_port()).await.map_err(|e| format!("backend not reachable: {e}"))?;
    let req = format!("POST {path} HTTP/1.1\r\nHost: {}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n", host_port());
    s.write_all(req.as_bytes()).await.map_err(|e| e.to_string())?;
    let mut buf = Vec::new();
    s.read_to_end(&mut buf).await.map_err(|e| e.to_string())?;
    let body = String::from_utf8_lossy(&buf);
    let json = body.split("\r\n\r\n").nth(1).unwrap_or("{}");
    let v: Value = serde_json::from_str(json).unwrap_or(Value::Null);
    match v["error"].as_str() {
        Some(e) if !e.is_empty() => Err(e.to_string()),
        _ => Ok(String::new()),
    }
}

// ───────────── update ─────────────
fn update(app: &mut App, msg: Message) -> Task<Message> {
    if debug_enabled() && matches!(msg, Message::Press(_) | Message::Release | Message::Settle | Message::Toggle | Message::Toggled(_)) {
        eprintln!("{:?} cursor=({:.0},{:.0}) grab=({:.0},{:.0}) saved=({},{}) drag={:?}", msg, app.cursor.x, app.cursor.y, app.grab.x, app.grab.y, app.saved.left, app.saved.top, app.drag);
    }
    match msg {
        Message::Ws(Event::Connected(c)) => {
            app.connected = c;
            if !c {
                app.recording = false;
                app.partial.clear();
                assign_str(&mut app.engine, "stopped");
            }
        }
        Message::Ws(Event::Server(v)) => app.apply(&v),
        Message::Cursor(p) => {
            if debug_enabled() && app.drag.is_some() {
                eprintln!("cursor=({:.0},{:.0}) grab=({:.0},{:.0}) saved=({},{})", p.x, p.y, app.grab.x, app.grab.y, app.saved.left, app.saved.top);
            }
            app.cursor = p;
            if app.drag.is_some() && !app.grab_set {
                // The window may not have had a cursor position before the press, so take the grab
                // point from the first position we see during the drag.
                app.grab = p;
                app.grab_set = true;
                return Task::none();
            }
            match app.drag {
                Some(Drag::Move) => {
                    // The cursor is reported relative to the window, which lags our own margin
                    // changes. Applying every event overshoots, so wait for the window to catch up.
                    if app.last_move.is_some_and(|t| t.elapsed() < std::time::Duration::from_millis(40)) {
                        return Task::none();
                    }
                    let (dx, dy) = ((p.x - app.grab.x) as i32, (p.y - app.grab.y) as i32);
                    if dx == 0 && dy == 0 {
                        return Task::none();
                    }
                    app.saved.left = (app.saved.left + dx).max(0);
                    app.saved.top = (app.saved.top + dy).max(0);
                    app.last_move = Some(std::time::Instant::now());
                    return Task::done(Message::MarginChange(margin(&app.saved)));
                }
                Some(Drag::Resize) => {
                    if app.last_move.is_some_and(|t| t.elapsed() < std::time::Duration::from_millis(40)) {
                        return Task::none();
                    }
                    app.last_move = Some(std::time::Instant::now());
                    app.saved.w = ((app.saved.w as f32 + p.x - app.grab.x).max(MIN_W as f32)) as u32;
                    app.saved.h = ((app.saved.h as f32 + p.y - app.grab.y).max(MIN_H as f32)) as u32;
                    app.grab = p;
                    return Task::done(Message::SizeChange((app.saved.w, app.saved.h)));
                }
                None => {}
            }
        }
        Message::Press(d) => {
            app.drag = Some(d);
            app.grab_set = false;
        }
        Message::Release => {
            match app.drag.take() {
                // Let the window catch up with the last margin change, then apply what the rate
                // limit dropped (the cursor offset still left over relative to the window).
                Some(Drag::Move) if app.grab_set => {
                    app.settle = true;
                    return Task::perform(tokio::time::sleep(std::time::Duration::from_millis(90)), |_| Message::Settle);
                }
                Some(_) => save(&app.saved),
                None => {}
            }
        }
        Message::Settle => {
            if std::mem::take(&mut app.settle) {
                let (dx, dy) = ((app.cursor.x - app.grab.x) as i32, (app.cursor.y - app.grab.y) as i32);
                if dx != 0 || dy != 0 {
                    app.saved.left = (app.saved.left + dx).max(0);
                    app.saved.top = (app.saved.top + dy).max(0);
                    save(&app.saved);
                    return Task::done(Message::MarginChange(margin(&app.saved)));
                }
                save(&app.saved);
            }
        }
        Message::Toggle => {
            app.note.clear();
            return Task::perform(http_post("/api/toggle"), Message::Toggled);
        }
        Message::Toggled(r) => {
            if let Err(e) = r {
                app.note = e;
            }
        }
        Message::OpacitySet(v) => {
            app.saved.opacity = v.clamp(0.2, 1.0);
            save(&app.saved);
        }
        Message::FontSet(v) => {
            app.saved.font = v.round().clamp(11.0, 32.0);
            save(&app.saved);
        }
        Message::TogglePop(p) => app.pop = if app.pop == Some(p) { None } else { Some(p) },
        Message::Tick => {
            app.pulse = !app.pulse;
            if app.copied_until.is_some_and(|t| t <= std::time::Instant::now()) {
                app.copied_until = None;
            }
        }
        // Distance from the bottom. Scrolled up -> hold the transcript still; back at the bottom -> live again.
        Message::Scrolled(from_bottom) => {
            if from_bottom > 6.0 {
                if app.frozen.is_none() {
                    app.frozen = Some(Frozen { turns: app.turns.clone(), partial: app.partial.clone() });
                }
            } else {
                app.frozen = None;
            }
        }
        Message::JumpLive => {
            app.frozen = None;
            return iced::widget::operation::scroll_to(SCROLL_ID, scrollable::AbsoluteOffset { x: 0.0, y: 0.0 });
        }
        Message::ToggleRomaji => {
            app.saved.romaji = !app.saved.romaji;
            save(&app.saved);
        }
        Message::Settings => {
            let _ = std::process::Command::new("xdg-open").arg(format!("http://{}", host_port())).spawn();
        }
        Message::Copy => {
            let mut body = String::new();
            for (i, t) in app.turns.iter().enumerate() {
                if i > 0 {
                    body.push_str("\n\n");
                }
                body.push_str(&app.name(&t.speaker));
                body.push_str(": ");
                body.push_str(&t.text);
                if app.saved.romaji && !t.romaji.is_empty() {
                    body.push('\n');
                    body.push_str(&t.romaji);
                }
            }
            if body.is_empty() {
                assign_str(&mut app.note, "Nothing to copy yet");
                return Task::none();
            }
            // Wayland only lets a window with keyboard focus set the clipboard; this one takes none,
            // so hand the text to wl-copy.
            return Task::perform(copy_text(body), Message::Copied);
        }
        // Quit needs a second click within 3 s so a stray click can't close the window mid-meeting
        Message::Quit => {
            if app.quit_armed {
                std::process::exit(0);
            }
            app.quit_armed = true;
            return Task::perform(tokio::time::sleep(std::time::Duration::from_secs(3)), |_| Message::QuitExpired);
        }
        Message::Copied(r) => match r {
            Ok(()) => {
                app.note.clear();
                app.copied_until = Some(std::time::Instant::now() + std::time::Duration::from_secs(2));
            }
            Err(e) => app.note = e,
        },
        Message::QuitExpired => app.quit_armed = false,
        _ => {}
    }
    Task::none()
}

fn subscription(app: &App) -> Subscription<Message> {
    let ws = Subscription::run(|| {
        iced::stream::channel(64, async |mut out| {
            let mut last_partial: HashMap<String, String> = HashMap::new();
            loop {
                if let Ok((mut ws, _)) = tokio_tungstenite::connect_async(args().url.as_str()).await {
                    let mut ws_recording = false;
                    let mut last_levels: Option<(u64, i64, bool)> = None;
                    last_partial.clear();
                    let _ = out.send(Message::Ws(Event::Connected(true))).await;
                    while let Some(Ok(frame)) = ws.next().await {
                        if let WsMessage::Text(t) = frame {
                            if let Ok(v) = serde_json::from_str::<Value>(t.as_str()) {
                                match v["type"].as_str().unwrap_or("") {
                                    "state" | "recording" => {
                                        ws_recording = v["recording"].as_bool().unwrap_or(false);
                                        last_levels = None;
                                        last_partial.clear();
                                    }
                                    "partial" => {
                                        let ch = v["channel"].as_str().unwrap_or("sys");
                                        let tx = v["text"].as_str().unwrap_or("");
                                        if !upsert_str(&mut last_partial, ch, tx) {
                                            continue;
                                        }
                                    }
                                    "levels" => {
                                        if !ws_recording {
                                            continue;
                                        }
                                        let elapsed = v["elapsed"].as_f64().unwrap_or(0.0) as u64;
                                        let lag = v["lag"].as_f64().unwrap_or(0.0);
                                        let key = (elapsed, (lag * 10.0).round() as i64, lag >= 0.1);
                                        if last_levels == Some(key) {
                                            continue;
                                        }
                                        last_levels = Some(key);
                                    }
                                    _ => {}
                                }
                                let _ = out.send(Message::Ws(Event::Server(v))).await;
                            }
                        }
                    }
                    let _ = out.send(Message::Ws(Event::Connected(false))).await;
                }
                tokio::time::sleep(std::time::Duration::from_secs(1)).await;
            }
        })
    });
    // Only listen to mouse movement / release during an active drag or settle so hovering never triggers redraws.
    let input = if app.drag.is_some() || app.settle {
        iced::event::listen_with(|e, _, _| match e {
            iced::Event::Mouse(mouse::Event::CursorMoved { position }) => Some(Message::Cursor(position)),
            iced::Event::Mouse(mouse::Event::ButtonReleased(mouse::Button::Left)) => Some(Message::Release),
            _ => None,
        })
    } else {
        Subscription::none()
    };
    // The blink only runs while something is blinking, so an idle window does not redraw.
    let tick = if app.recording || app.copied_until.is_some() {
        iced::time::every(std::time::Duration::from_millis(550)).map(|_| Message::Tick)
    } else {
        Subscription::none()
    };
    Subscription::batch([ws, input, tick])
}

// ───────────── view ─────────────
fn view(app: &App) -> Element<'_, Message> {
    let f = app.saved.font;
    let micro = app.saved.w < 360 || app.saved.h < 260;
    let side = if micro { 10.0 } else { 16.0 };

    // ── header: status | drag handle | controls
    let (dot, status): (Color, Cow<'_, str>) = if !app.connected {
        (STATUS_ERROR, Cow::Borrowed("Backend offline"))
    } else if app.engine == "starting" {
        (STATUS_LOADING, Cow::Borrowed(if app.detail.is_empty() { "Loading model" } else { app.detail.as_str() }))
    } else if app.engine != "ready" {
        (STATUS_ERROR, Cow::Owned(format!("Engine {}", app.engine)))
    } else if app.recording {
        let s = app.elapsed as u64;
        (STATUS_LIVE, Cow::Owned(format!("Live {:02}:{:02}", s / 60, s % 60)))
    } else {
        (STATUS_READY, Cow::Borrowed("Ready"))
    };
    let dot_a = if app.recording && !app.pulse { 0.35 } else { 1.0 };
    let lag_pill: Element<'_, Message> = if app.recording && app.lag >= 0.1 && !micro {
        container(text(format!("{:.1}s", app.lag)).size(11).color(MUTED)).padding([2, 8]).style(|_| container::Style { background: Some(Color::from_rgba(1.0, 1.0, 1.0, ALPHA_PILL_FILL).into()), border: Border { radius: 999.0.into(), ..Default::default() }, ..Default::default() }).into()
    } else if app.recording && micro {
        text(format!("· {:.1}s", app.lag)).size(11).color(MUTED).into()
    } else {
        Space::new().into()
    };
    let drag_pill: Element<'_, Message> = if micro {
        Space::new().width(Length::Fill).into()
    } else {
        container(container(Space::new()).width(36).height(4).style(|_| container::Style { background: Some(Color::from_rgba(1.0, 1.0, 1.0, ALPHA_DRAG_HANDLE).into()), border: Border { radius: 2.0.into(), ..Default::default() }, ..Default::default() }))
            .width(Length::Fill)
            .center_x(Length::Fill)
            .into()
    };
    let romaji_btn: Element<'_, Message> = if !micro && app.romaji_turns > 0 {
        button(text("Romaji").size(11)).padding([3, 8]).style(pill_style(tint(INK, if app.saved.romaji { 0.14 } else { 0.05 }), if app.saved.romaji { INK } else { MUTED })).on_press(Message::ToggleRomaji).into()
    } else {
        Space::new().into()
    };
    let aa = button(container(text("Aa").size(13).font(MEDIUM)).center_x(Length::Fill).center_y(Length::Fill)).width(28).height(28).padding(0).style(ghost_style(if app.pop == Some(Pop::Font) { INK } else { MUTED })).on_press(Message::TogglePop(Pop::Font));
    let close: Element<'_, Message> = if app.quit_armed {
        button(text("Quit?").size(12).font(MEDIUM)).padding([5, 10]).style(pill_style(tint(DANGER, 0.22), DANGER)).on_press(Message::Quit).into()
    } else {
        icon_btn(Icon::Close, MUTED, Message::Quit)
    };
    let header = mouse_area(
        container(
            row![
                container(Space::new()).width(8).height(8).style(move |_| container::Style { background: Some(tint(dot, dot_a).into()), border: Border { radius: 4.0.into(), ..Default::default() }, ..Default::default() }),
                text(status).size(13).font(MEDIUM).color(INK),
                lag_pill,
                drag_pill,
                romaji_btn,
                aa,
                icon_btn(Icon::Glass, if app.pop == Some(Pop::Glass) { INK } else { MUTED }, Message::TogglePop(Pop::Glass)),
                close,
            ]
            .spacing(if micro { 4 } else { 8 })
            .align_y(iced::Alignment::Center),
        )
        .padding(Padding { top: 8.0, right: side - 4.0, bottom: 4.0, left: side })
        .width(Length::Fill),
    )
    .on_press(Message::Press(Drag::Move))
    .interaction(mouse::Interaction::Grab);

    // ── transcript (frozen copy while the reader is scrolled up)
    let (turns, partial): (&VecDeque<Turn>, &HashMap<String, String>) = match &app.frozen {
        Some(fz) => (&fz.turns, &fz.partial),
        None => (&app.turns, &app.partial),
    };
    let lh = LineHeight::Relative(1.5);
    let mut col = column![].spacing(2).padding(Padding { top: 22.0, right: side, bottom: 8.0, left: side });
    if turns.is_empty() && partial.values().all(|p| p.is_empty()) {
        let hint = if !app.connected { "Waiting for the transcriber. Start it with:  uv run lmt" } else if app.engine != "ready" { if app.detail.is_empty() { "The speech model is loading…" } else { app.detail.as_str() } } else { "No captions yet. Press Start, then join your call." };
        col = col.push(text(hint).size(f).line_height(lh).color(MUTED));
    }
    let mut prev: Option<&str> = None;
    for t in turns {
        let mut turn = column![].spacing(0);
        if prev != Some(t.speaker.as_str()) {
            turn = turn.push(container(speaker_header(app, &t.speaker)).padding(Padding { top: if prev.is_some() { 10.0 } else { 0.0 }, right: 0.0, bottom: 3.0, left: 0.0 }));
        }
        turn = turn.push(turn_body(t, f));
        if app.saved.romaji && !t.romaji.is_empty() {
            turn = turn.push(text(t.romaji.as_str()).size(f * 0.8).line_height(lh).color(MUTED));
        }
        col = col.push(container(turn).padding(Padding { top: if prev == Some(t.speaker.as_str()) { 6.0 } else { 0.0 }, ..Padding::ZERO }));
        prev = Some(t.speaker.as_str());
    }
    for ch in ["sys", "mic"] {
        if let Some(p) = partial.get(ch).filter(|p| !p.is_empty()) {
            let who = if ch == "mic" { "you" } else if app.last_sys.is_empty() { "others" } else { app.last_sys.as_str() };
            let caret = if app.pulse || !app.recording { "▏" } else { " " };
            let mut part = column![].spacing(0);
            if prev != Some(who) {
                part = part.push(container(speaker_header(app, who)).padding(Padding { top: if prev.is_some() { 10.0 } else { 0.0 }, right: 0.0, bottom: 3.0, left: 0.0 }));
            }
            let mut line = String::with_capacity(p.len() + caret.len());
            line.push_str(p);
            line.push_str(caret);
            part = part.push(text(line).size(f).line_height(lh).color(MUTED));
            col = col.push(container(part).padding(Padding { top: if prev == Some(who) { 6.0 } else { 0.0 }, ..Padding::ZERO }));
            prev = Some("");
        }
    }
    let body = scrollable(col)
        .id(SCROLL_ID)
        .direction(Direction::Vertical(Scrollbar::new().width(4).scroller_width(4).margin(2).anchor(scrollable::Anchor::End)))
        .on_scroll(|v| Message::Scrolled(v.absolute_offset().y))
        .width(Length::Fill)
        .height(Length::Fill)
        .style(|_, status| {
            let hot = !matches!(status, scrollable::Status::Active { .. });
            let rail = scrollable::Rail {
                background: None,
                border: Border::default(),
                scroller: scrollable::Scroller { background: Color::from_rgba(1.0, 1.0, 1.0, if hot { ALPHA_SCROLLER } else { 0.0 }).into(), border: Border { radius: 2.0.into(), ..Default::default() } },
            };
            scrollable::Style { container: container::Style::default(), vertical_rail: rail, horizontal_rail: rail, gap: None, auto_scroll: scrollable::AutoScroll { background: Color::TRANSPARENT.into(), border: Border::default(), shadow: Default::default(), icon: Color::TRANSPARENT } }
        });

    // ── footer: Stop | note | Copy, Settings
    let rec: Element<'_, Message> = if app.recording {
        button(row![icon(Icon::Stop, 12.0, DANGER), text("Stop").size(14).font(MEDIUM)].spacing(8).align_y(iced::Alignment::Center))
            .padding([7, 16])
            .style(pill_style(tint(DANGER_TINT, ALPHA_DANGER_TINT), DANGER))
            .on_press(Message::Toggle)
            .into()
    } else {
        let ready = app.connected && app.engine == "ready";
        let b = button(row![icon(Icon::Play, 12.0, INK_ON_LIGHT), text("Start").size(14).font(MEDIUM)].spacing(8).align_y(iced::Alignment::Center))
            .padding([7, 16])
            .style(pill_style(INK, INK_ON_LIGHT));
        if ready { b.on_press(Message::Toggle).into() } else { b.into() }
    };
    let copied = app.copied_until.is_some();
    let note: Element<'_, Message> = if micro || app.note.is_empty() { Space::new().into() } else { text(app.note.as_str()).size(12).color(DANGER).into() };
    let footer = row![
        rec,
        note,
        Space::new().width(Length::Fill),
        ghost_btn(Icon::Copy, if copied { "Copied" } else { "Copy" }, micro, Message::Copy),
        ghost_btn(Icon::Settings, "Settings", micro, Message::Settings),
    ]
    .spacing(4)
    .width(Length::Fill)
    .align_y(iced::Alignment::Center)
    .padding(Padding { top: 6.0, right: 28.0, bottom: 8.0, left: side - 4.0 }); // right: keep clear of the resize grip

    let grip = mouse_area(container(icon(Icon::Grip, 16.0, tint(MUTED, 0.75))).padding(Padding { top: 10.0, right: 5.0, bottom: 5.0, left: 10.0 })).on_press(Message::Press(Drag::Resize)).interaction(mouse::Interaction::ResizingDiagonallyDown);

    let alpha = app.saved.opacity;
    let surface = surface_at(alpha);
    let panel = container(column![header, body, footer]).width(Length::Fill).height(Length::Fill).style(move |_| container::Style {
        background: Some(surface.into()),
        border: Border { radius: RADIUS_WINDOW.into(), width: 1.0, color: Color::from_rgba(1.0, 1.0, 1.0, ALPHA_HAIRLINE) },
        // no drop shadow: the layer surface ends at the window edge, so a shadow would paint dark square corners
        ..Default::default()
    });

    // Soft fade where text scrolls under the header (a gradient cover: layer-shell has no mask).
    let cover = Color { a: (alpha * 0.9).min(0.94), ..SURFACE };
    let fade = container(Space::new()).width(Length::Fill).height(28).style(move |_| container::Style {
        background: Some(Background::Gradient(gradient::Linear::new(Radians(std::f32::consts::PI)).add_stop(0.0, cover).add_stop(1.0, Color { a: 0.0, ..cover }).into())),
        ..Default::default()
    });
    let fade_layer = container(column![Space::new().height(40), fade]).width(Length::Fill).height(Length::Fill).padding([0, 1]);

    let mut layers: Vec<Element<'_, Message>> = Vec::with_capacity(5);
    layers.push(panel.into());
    layers.push(fade_layer.into());

    // Jump to live (only while the transcript is held still)
    if let Some(fz) = &app.frozen {
        let fresh = app.turns.len().saturating_sub(fz.turns.len());
        let label: Cow<'static, str> = if fresh > 0 { Cow::Owned(format!("Jump to live  ·  {fresh} new")) } else { Cow::Borrowed("Jump to live") };
        let pill = button(row![text(label).size(13).font(MEDIUM), icon(Icon::Down, 14.0, INK)].spacing(6).align_y(iced::Alignment::Center))
            .padding([7, 14])
            .style(|_, status| {
                let hover = matches!(status, button::Status::Hovered | button::Status::Pressed);
                button::Style { background: Some(if hover { SURFACE_PILL_HOVER } else { SURFACE_PILL }.into()), text_color: INK, border: Border { radius: 999.0.into(), width: 1.0, color: Color::from_rgba(1.0, 1.0, 1.0, ALPHA_HAIRLINE_STRONG) }, shadow: iced::Shadow { color: Color::from_rgba(0.0, 0.0, 0.0, 0.4), offset: iced::Vector::new(0.0, 3.0), blur_radius: 10.0 }, ..Default::default() }
            })
            .on_press(Message::JumpLive);
        layers.push(container(pill).width(Length::Fill).height(Length::Fill).align_x(iced::alignment::Horizontal::Center).align_y(iced::alignment::Vertical::Bottom).padding(Padding { top: 0.0, right: 0.0, bottom: if micro { 46.0 } else { 54.0 }, left: 0.0 }).into());
    }

    // Header popovers: a slider under the button that opened it
    if let Some(pop) = app.pop {
        let (label, value, range, step, msg): (&str, String, std::ops::RangeInclusive<f32>, f32, fn(f32) -> Message) = match pop {
            Pop::Font => ("Text size", format!("{:.0} px", app.saved.font), 11.0..=32.0, 1.0, Message::FontSet),
            Pop::Glass => ("Opacity", format!("{:.0}%", app.saved.opacity * 100.0), 0.2..=1.0, 0.02, Message::OpacitySet),
        };
        let cur = if pop == Pop::Font { app.saved.font } else { app.saved.opacity };
        let sl = slider(range, cur, msg).step(step).width(150).style(|_, _| slider::Style {
            rail: slider::Rail { backgrounds: (INK.into(), Color::from_rgba(1.0, 1.0, 1.0, 0.18).into()), width: 4.0, border: Border { radius: 2.0.into(), ..Default::default() } },
            handle: slider::Handle { shape: slider::HandleShape::Circle { radius: 7.0 }, background: INK.into(), border_width: 0.0, border_color: Color::TRANSPARENT },
        });
        let card = container(column![row![text(label).size(12).font(MEDIUM).color(MUTED), Space::new().width(Length::Fill), text(value).size(12).color(INK)], sl].spacing(8))
            .padding(12)
            .width(190)
            .style(|_| container::Style { background: Some(SURFACE_RAISED.into()), border: Border { radius: RADIUS_CARD.into(), width: 1.0, color: Color::from_rgba(1.0, 1.0, 1.0, ALPHA_HAIRLINE_STRONG) }, shadow: iced::Shadow { color: Color::from_rgba(0.0, 0.0, 0.0, 0.45), offset: iced::Vector::new(0.0, 6.0), blur_radius: 16.0 }, ..Default::default() });
        layers.push(container(card).width(Length::Fill).height(Length::Fill).align_x(iced::alignment::Horizontal::Right).padding(Padding { top: 42.0, right: 10.0, bottom: 0.0, left: 0.0 }).into());
    }

    layers.push(container(grip).width(Length::Fill).height(Length::Fill).align_x(iced::alignment::Horizontal::Right).align_y(iced::alignment::Vertical::Bottom).into());
    stack(layers).into()
}

fn style(_: &App, _: &Theme) -> iced::theme::Style {
    iced::theme::Style { background_color: Color::TRANSPARENT, text_color: INK }
}

fn namespace() -> String {
    "lmt-overlay".into()
}

fn main() -> Result<(), iced_layershell::Error> {
    let s = load_saved();
    application(App::new, namespace, update, view)
        .style(style)
        .subscription(subscription)
        .settings(Settings {
            layer_settings: LayerShellSettings {
                size: Some((s.w, s.h)),
                anchor: Anchor::Top | Anchor::Left,
                layer: Layer::Overlay,
                margin: margin(&s),
                exclusive_zone: 0,
                keyboard_interactivity: KeyboardInteractivity::None,
                events_transparent: false,
                start_mode: StartMode::Active,
            },
            ..Default::default()
        })
        .run()
}

#[cfg(test)]
mod tests {
    use super::*;

    /// The recorded session every client must survive (protocol/fixtures/v1_replay.jsonl, also checked by the Python
    /// contract test): every message type, an unknown type, an unknown field and a legacy segment without lang/ruby.
    const REPLAY: &str = include_str!("../../protocol/fixtures/v1_replay.jsonl");

    fn replayed() -> App {
        let mut app = App::default();
        for line in REPLAY.lines().filter(|l| !l.trim().is_empty()) {
            let v: Value = serde_json::from_str(line).expect("fixture line is valid JSON");
            app.apply(&v);
        }
        app
    }

    #[test]
    fn replay_does_not_panic_and_builds_a_transcript() {
        let app = replayed();
        assert!(!app.turns.is_empty(), "final segments become turns");
        assert!(app.turns.iter().all(|t| !t.text.is_empty() && !t.runs.is_empty()));
    }

    #[test]
    fn replay_keeps_japanese_ruby_and_romaji() {
        let app = replayed();
        assert!(app.turns.iter().any(|t| t.runs.iter().any(|r| !r.ruby.is_empty())), "furigana survives");
        assert!(app.turns.iter().any(|t| !t.romaji.is_empty()), "romaji survives");
    }

    #[test]
    fn unknown_message_types_and_fields_are_ignored() {
        let mut app = App::default();
        let before = app.turns.len();
        app.apply(&serde_json::json!({"type": "from_the_future", "x": 1}));
        app.apply(&serde_json::json!({"type": "partial", "channel": "sys", "text": "hi", "new_field": [1, 2]}));
        assert_eq!(app.turns.len(), before);
        assert_eq!(app.partial.get("sys").map(String::as_str), Some("hi"));
    }

    #[test]
    fn a_pause_longer_than_the_gap_starts_a_new_line_for_the_same_speaker() {
        let mut app = App::default();
        app.push("sys:1", "one", "en", vec![], "", 0.0, 1.0);
        app.push("sys:1", "two", "en", vec![], "", 1.5, 2.0);
        app.push("sys:1", "three", "en", vec![], "", 6.0, 7.0);
        assert_eq!(app.turns.len(), 2);
    }

    #[test]
    fn romaji_and_ruby_counters_stay_in_sync_across_merges_and_eviction() {
        let mut app = App::default();
        app.push("sys:1", "hello", "en", vec![], "", 0.0, 1.0);
        assert_eq!(app.romaji_turns, 0);
        assert!(!app.turns[0].has_ruby);

        // Merge into the same turn with ruby + romaji
        app.push("sys:1", "日本語", "ja", vec![("日本語".into(), "にほんご".into())], "nihongo", 1.5, 2.0);
        assert_eq!(app.turns.len(), 1);
        assert_eq!(app.romaji_turns, 1);
        assert!(app.turns[0].has_ruby);

        // Push 200 plain turns to evict the first turn
        for i in 1..=200 {
            let t = (i as f64) * 10.0;
            app.push("sys:2", "plain", "en", vec![], "", t, t + 1.0);
        }
        assert_eq!(app.turns.len(), 200);
        assert_eq!(app.romaji_turns, 0);
    }

    #[test]
    fn upsert_str_detects_unchanged_values() {
        let mut m = HashMap::new();
        assert!(upsert_str(&mut m, "sys", "hello"));
        assert!(!upsert_str(&mut m, "sys", "hello"));
        assert!(upsert_str(&mut m, "sys", "hello world"));
        assert_eq!(m.get("sys").map(String::as_str), Some("hello world"));
    }
}
