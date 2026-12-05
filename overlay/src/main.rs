// lmt-overlay: the whole transcriber as one native floating window.
// Transparent, always on top (Wayland layer-shell), draggable, resizable, with its own Start/Stop.
// It talks to the Python backend over /ws (live events) and HTTP (/api/toggle).
use std::collections::HashMap;
use std::path::PathBuf;

use iced::futures::{SinkExt, StreamExt};
use iced::widget::span;
use iced::widget::text::Span;
use iced::widget::{button, column, container, mouse_area, rich_text, row, scrollable, text, Space};
use iced::{mouse, Border, Color, Element, Length, Padding, Point, Subscription, Task, Theme};
use iced_layershell::application;
use iced_layershell::reexport::{Anchor, KeyboardInteractivity, Layer};
use iced_layershell::settings::{LayerShellSettings, Settings, StartMode};
use iced_layershell::to_layer_message;
use serde_json::{json, Value};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio_tungstenite::tungstenite::Message as WsMessage;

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

/// "ws://127.0.0.1:8700/ws" -> ("127.0.0.1:8700")
fn host_port() -> String {
    args().url.trim_start_matches("ws://").trim_start_matches("wss://").split('/').next().unwrap_or("127.0.0.1:8700").to_string()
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
        Saved { left: 120, top: 120, w: 520, h: 400, opacity: 0.86, font: 17.0, romaji: true }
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
    Opacity(f32),
    Font(f32),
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
    turns: Vec<Turn>,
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
}

impl App {
    fn new() -> Self {
        App { saved: load_saved(), engine: "stopped".into(), ..Default::default() }
    }

    /// Append a finished line. Same speaker AND a short pause -> same paragraph; a longer silence starts a new one.
    fn push(&mut self, speaker: &str, text: &str, lang: &str, ruby: Vec<(String, String)>, romaji: &str, start: f64, end: f64) {
        let gap = args().pause;
        match self.turns.last_mut() {
            Some(t) if t.speaker == speaker && start - t.end <= gap => {
                let tight = t.text.chars().last().is_some_and(is_cjk) || text.chars().next().is_some_and(is_cjk);
                join_text(&mut t.text, text);
                let sep = if tight { "" } else { " " };
                t.runs.push(Run { text: format!("{sep}{text}"), lang: lang.to_string(), ruby });
                if !romaji.is_empty() {
                    if !t.romaji.is_empty() {
                        t.romaji.push(' ');
                    }
                    t.romaji.push_str(romaji);
                }
                t.end = end;
            }
            _ => self.turns.push(Turn { speaker: speaker.to_string(), text: text.to_string(), runs: vec![Run { text: text.to_string(), lang: lang.to_string(), ruby }], romaji: romaji.to_string(), end }),
        }
        if self.turns.len() > 200 {
            self.turns.remove(0);
        }
        if speaker != "you" {
            self.last_sys = speaker.to_string();
        }
    }

    fn names_from(&mut self, speakers: &Value) {
        if let Some(arr) = speakers.as_array() {
            for s in arr {
                if let (Some(k), Some(n)) = (s["key"].as_str(), s["name"].as_str()) {
                    self.names.insert(k.to_string(), n.to_string());
                }
            }
        }
    }

    fn load_session(&mut self, sess: &Value) {
        self.turns.clear();
        if let Some(o) = sess["names"].as_object() {
            for (k, v) in o {
                if let Some(n) = v.as_str() {
                    self.names.insert(k.clone(), n.to_string());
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
                self.engine = m["engine"]["status"].as_str().unwrap_or("stopped").to_string();
                self.detail = m["engine"]["detail"].as_str().unwrap_or("").to_string();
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
                self.partial.insert(m["channel"].as_str().unwrap_or("sys").to_string(), m["text"].as_str().unwrap_or("").to_string());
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
            "error" | "warn" => self.note = m["message"].as_str().unwrap_or("").to_string(),
            _ => {}
        }
    }

    fn name(&self, key: &str) -> String {
        if let Some(n) = self.names.get(key) {
            return n.clone();
        }
        match key {
            "you" => "You".into(),
            "others" => "Others".into(),
            k => format!("Speaker {}", k.split(':').nth(1).unwrap_or("?")),
        }
    }
}

// ───────────── helpers ─────────────
/// Text colour per spoken language: Indonesian white, Japanese red, English blue.
fn lang_color(lang: &str) -> Color {
    match lang {
        "ja" => Color::from_rgb8(0xFF, 0x6B, 0x6B),
        "en" => Color::from_rgb8(0x6C, 0xB6, 0xFF),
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
    if t.runs.iter().all(|r| r.ruby.is_empty()) {
        return rich_text(t.runs.iter().map(|r| span(r.text.clone()).color(lang_color(&r.lang))).collect::<Vec<Span<'_, ()>>>()).size(f).into();
    }
    let cell = |top: String, base: String, c: Color| -> Element<'a, Message> {
        column![text(if top.is_empty() { " ".to_string() } else { top }).size(f * 0.5).color(Color { a: 0.85, ..c }), text(base).size(f).color(c)].align_x(iced::Alignment::Center).into()
    };
    let mut cells: Vec<Element<'a, Message>> = vec![];
    for r in &t.runs {
        let c = lang_color(&r.lang);
        if r.ruby.is_empty() {
            for w in r.text.split_inclusive(' ') {
                cells.push(cell(String::new(), w.to_string(), c));
            }
        } else {
            if r.text.starts_with(' ') {
                cells.push(cell(String::new(), " ".to_string(), c));     // the space between the previous run and this one
            }
            for (surf, rd) in &r.ruby {
                cells.push(cell(rd.clone(), surf.clone(), c));
            }
        }
    }
    row(cells).wrap().vertical_spacing(2.0).into()
}

fn speaker_color(key: &str) -> Color {
    const SYS: [u32; 7] = [0x6fb4ee, 0xb6a0f2, 0xee93b8, 0xd9c473, 0x77cc9f, 0xf0a06e, 0x7fd0d6];
    let hex = match key {
        "you" => 0xececee,
        "others" => SYS[0],
        k => SYS[(k.split(':').nth(1).and_then(|x| x.parse::<usize>().ok()).unwrap_or(1).max(1) - 1) % SYS.len()],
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

fn clock(sec: f64) -> String {
    let s = sec as u64;
    format!("{:02}:{:02}", s / 60, s % 60)
}

const INK: Color = Color::from_rgb(0.925, 0.925, 0.933);
const MUTED: Color = Color::from_rgb(0.62, 0.64, 0.68);

fn btn_style(bg: Option<Color>, fg: Color) -> impl Fn(&Theme, button::Status) -> button::Style {
    move |_, status| {
        let hover = matches!(status, button::Status::Hovered | button::Status::Pressed);
        let base = bg.unwrap_or(Color::from_rgba(1.0, 1.0, 1.0, if hover { 0.16 } else { 0.06 }));
        let background = if bg.is_some() && hover { Color { a: 0.88, ..base } } else { base };
        button::Style { background: Some(background.into()), text_color: fg, border: Border { radius: 8.0.into(), width: if bg.is_some() { 0.0 } else { 1.0 }, color: Color::from_rgba(1.0, 1.0, 1.0, 0.10) }, ..Default::default() }
    }
}

fn small_btn<'a>(label: &'a str, msg: Message) -> Element<'a, Message> {
    button(text(label).size(13)).padding([6, 11]).style(btn_style(None, INK)).on_press(msg).into()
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
    if std::env::var_os("LMT_DEBUG").is_some() && matches!(msg, Message::Press(_) | Message::Release | Message::Settle | Message::Toggle | Message::Toggled(_)) {
        eprintln!("{:?} cursor=({:.0},{:.0}) grab=({:.0},{:.0}) saved=({},{}) drag={:?}", msg, app.cursor.x, app.cursor.y, app.grab.x, app.grab.y, app.saved.left, app.saved.top, app.drag);
    }
    match msg {
        Message::Ws(Event::Connected(c)) => {
            app.connected = c;
            if !c {
                app.recording = false;
                app.partial.clear();
                app.engine = "stopped".into();
            }
        }
        Message::Ws(Event::Server(v)) => app.apply(&v),
        Message::Cursor(p) => {
            if std::env::var_os("LMT_DEBUG").is_some() && app.drag.is_some() {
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
        Message::Opacity(d) => {
            app.saved.opacity = (app.saved.opacity + d).clamp(0.2, 1.0);
            save(&app.saved);
        }
        Message::Font(d) => {
            app.saved.font = (app.saved.font + d).clamp(11.0, 40.0);
            save(&app.saved);
        }
        Message::ToggleRomaji => {
            app.saved.romaji = !app.saved.romaji;
            save(&app.saved);
        }
        Message::Settings => {
            let _ = std::process::Command::new("xdg-open").arg(format!("http://{}", host_port())).spawn();
        }
        Message::Copy => {
            let body: String = app
                .turns
                .iter()
                .map(|t| {
                    let mut s = format!("{}: {}", app.name(&t.speaker), t.text);
                    if app.saved.romaji && !t.romaji.is_empty() {
                        s.push_str(&format!("\n{}", t.romaji));
                    }
                    s
                })
                .collect::<Vec<_>>()
                .join("\n\n");
            if body.is_empty() {
                app.note = "Nothing to copy yet".into();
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
        Message::Copied(r) => app.note = match r { Ok(()) => "Copied".into(), Err(e) => e },
        Message::QuitExpired => app.quit_armed = false,
        _ => {}
    }
    Task::none()
}

fn subscription(_: &App) -> Subscription<Message> {
    let ws = Subscription::run(|| {
        iced::stream::channel(64, async |mut out| loop {
            if let Ok((mut ws, _)) = tokio_tungstenite::connect_async(args().url.as_str()).await {
                let _ = out.send(Message::Ws(Event::Connected(true))).await;
                while let Some(Ok(frame)) = ws.next().await {
                    if let WsMessage::Text(t) = frame {
                        if let Ok(v) = serde_json::from_str::<Value>(t.as_str()) {
                            let _ = out.send(Message::Ws(Event::Server(v))).await;
                        }
                    }
                }
                let _ = out.send(Message::Ws(Event::Connected(false))).await;
            }
            tokio::time::sleep(std::time::Duration::from_secs(1)).await;
        })
    });
    let input = iced::event::listen_with(|e, _, _| match e {
        iced::Event::Mouse(mouse::Event::CursorMoved { position }) => Some(Message::Cursor(position)),
        iced::Event::Mouse(mouse::Event::ButtonReleased(mouse::Button::Left)) => Some(Message::Release),
        _ => None,
    });
    Subscription::batch([ws, input])
}

// ───────────── view ─────────────
fn view(app: &App) -> Element<'_, Message> {
    let f = app.saved.font;

    // header (drag handle)
    let (dot, status) = if !app.connected {
        (Color::from_rgb(0.83, 0.23, 0.25), "Backend offline".to_string())
    } else if app.engine == "starting" {
        (Color::from_rgb(0.85, 0.64, 0.23), if app.detail.is_empty() { "Loading model".to_string() } else { app.detail.clone() })
    } else if app.engine != "ready" {
        (Color::from_rgb(0.83, 0.23, 0.25), format!("Engine {}", app.engine))
    } else if app.recording {
        (Color::from_rgb(0.83, 0.23, 0.25), if app.lag >= 0.5 { format!("Live {}  ·  {:.1}s behind", clock(app.elapsed), app.lag) } else { format!("Live {}", clock(app.elapsed)) })
    } else {
        (Color::from_rgb(0.30, 0.70, 0.44), "Ready".to_string())
    };
    let header = mouse_area(
        container(
            row![
                container(Space::new()).width(8).height(8).style(move |_| container::Style { background: Some(dot.into()), border: Border { radius: 4.0.into(), ..Default::default() }, ..Default::default() }),
                text(status).size(13).color(MUTED),
                Space::new().width(Length::Fill),
                text("Aa").size(13).color(MUTED),
                small_btn("−", Message::Font(-1.0)),
                small_btn("+", Message::Font(1.0)),
                text("◐").size(14).color(MUTED),
                small_btn("−", Message::Opacity(-0.08)),
                small_btn("+", Message::Opacity(0.08)),
                if app.turns.iter().any(|t| !t.romaji.is_empty()) { Element::from(button(text(if app.saved.romaji { "Romaji on" } else { "Romaji off" }).size(12)).padding([3, 8]).style(btn_style(None, if app.saved.romaji { INK } else { MUTED })).on_press(Message::ToggleRomaji)) } else { Space::new().into() },
            ]
            .spacing(8)
            .align_y(iced::Alignment::Center),
        )
        .padding([10, 14])
        .width(Length::Fill),
    )
    .on_press(Message::Press(Drag::Move))
    .interaction(mouse::Interaction::Grab);

    // transcript
    let mut col = column![].spacing(10).padding(Padding { top: 4.0, right: 14.0, bottom: 8.0, left: 14.0 });
    if app.turns.is_empty() && app.partial.values().all(|p| p.is_empty()) {
        let hint = if !app.connected { "Waiting for the transcriber. Start it with:  uv run lmt" } else if app.engine != "ready" { if app.detail.is_empty() { "The speech model is loading…" } else { app.detail.as_str() } } else { "Press Start, then join your call. Your mic shows as You; other voices are split into Speaker 1, 2, 3…" };
        col = col.push(text(hint).size(f).color(MUTED));
    }
    for t in &app.turns {
        let mut turn = column![text(app.name(&t.speaker)).size(f * 0.72).color(speaker_color(&t.speaker)), turn_body(t, f)].spacing(1);
        if app.saved.romaji && !t.romaji.is_empty() {
            turn = turn.push(text(t.romaji.clone()).size(f * 0.8).color(MUTED));
        }
        col = col.push(turn);
    }
    for ch in ["sys", "mic"] {
        if let Some(p) = app.partial.get(ch).filter(|p| !p.is_empty()) {
            let who = if ch == "mic" { "you".to_string() } else if app.last_sys.is_empty() { "others".into() } else { app.last_sys.clone() };
            col = col.push(column![text(app.name(&who)).size(f * 0.72).color(speaker_color(&who)), text(p.clone()).size(f).color(Color { a: 0.7, ..INK })].spacing(1));
        }
    }
    let body = scrollable(col).anchor_bottom().width(Length::Fill).height(Length::Fill);

    // footer
    let rec = if app.recording {
        button(text("Stop").size(14)).padding([7, 16]).style(btn_style(Some(Color::from_rgb(0.78, 0.18, 0.21)), Color::WHITE)).on_press(Message::Toggle)
    } else {
        let ready = app.connected && app.engine == "ready";
        let b = button(text("Start").size(14)).padding([7, 16]).style(btn_style(Some(INK), Color::from_rgb(0.07, 0.07, 0.08)));
        if ready { b.on_press(Message::Toggle) } else { b }
    };
    let note = text(app.note.clone()).size(12).color(Color::from_rgb(0.95, 0.55, 0.55));
    let footer = row![
        rec,
        note,
        Space::new().width(Length::Fill),
        small_btn("Copy", Message::Copy),
        small_btn("Settings", Message::Settings),
        Space::new().width(10),
        button(text(if app.quit_armed { "Click again to quit" } else { "Quit" }).size(13)).padding([6, 11]).style(btn_style(if app.quit_armed { Some(Color::from_rgb(0.78, 0.18, 0.21)) } else { None }, if app.quit_armed { Color::WHITE } else { Color::from_rgb(0.95, 0.55, 0.55) })).on_press(Message::Quit),
    ]
    .spacing(6)
    .width(Length::Fill)
    .align_y(iced::Alignment::Center)
    .padding(Padding { top: 8.0, right: 30.0, bottom: 8.0, left: 12.0 }); // right: keep clear of the resize grip

    let grip = mouse_area(container(text("◢").size(14).color(Color { a: 0.85, ..MUTED })).padding([0, 4])).on_press(Message::Press(Drag::Resize)).interaction(mouse::Interaction::ResizingDiagonallyDown);

    let alpha = app.saved.opacity;
    let panel = container(column![header, body, footer]).width(Length::Fill).height(Length::Fill).style(move |_| container::Style {
        background: Some(Color::from_rgba(0.07, 0.07, 0.08, alpha).into()),
        border: Border { radius: 14.0.into(), width: 1.0, color: Color::from_rgba(1.0, 1.0, 1.0, 0.12) },
        ..Default::default()
    });

    iced::widget::stack![panel, container(grip).width(Length::Fill).height(Length::Fill).align_x(iced::alignment::Horizontal::Right).align_y(iced::alignment::Vertical::Bottom)].into()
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
