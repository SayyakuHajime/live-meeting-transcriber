// GENERATED from design/tokens.json by tools/gen_tokens.py. Do not edit by hand.
#![allow(dead_code)]
use iced::Color;

pub const SURFACE: Color = Color::from_rgb8(0x10, 0x12, 0x18);
pub const SURFACE_RAISED: Color = Color::from_rgb8(0x1B, 0x1D, 0x24);
pub const SURFACE_PILL: Color = Color::from_rgb8(0x2B, 0x2E, 0x38);
pub const SURFACE_PILL_HOVER: Color = Color::from_rgb8(0x36, 0x3A, 0x46);
pub const INK: Color = Color::from_rgb8(0xF3, 0xF4, 0xF6);
pub const INK_ON_LIGHT: Color = Color::from_rgb8(0x12, 0x12, 0x14);
pub const MUTED: Color = Color::from_rgb8(0x9C, 0xA3, 0xAF);
pub const DANGER: Color = Color::from_rgb8(0xF8, 0x71, 0x71);
pub const DANGER_TINT: Color = Color::from_rgb8(0xEF, 0x44, 0x44);
pub const STATUS_LIVE: Color = Color::from_rgb8(0xEF, 0x44, 0x44);
pub const STATUS_READY: Color = Color::from_rgb8(0x34, 0xD3, 0x99);
pub const STATUS_LOADING: Color = Color::from_rgb8(0xF2, 0xB8, 0x4D);
pub const STATUS_ERROR: Color = Color::from_rgb8(0xF8, 0x71, 0x71);
pub const SPEAKER_YOU: Color = Color::from_rgb8(0x34, 0xD3, 0x99);
pub const SPEAKER_OTHERS: Color = Color::from_rgb8(0x60, 0xA5, 0xFA);
pub const LANG_JA: Color = Color::from_rgb8(0xFC, 0xA5, 0xA5);
pub const LANG_EN: Color = Color::from_rgb8(0x93, 0xC5, 0xFD);
pub const SUMI: Color = Color::from_rgb8(0x0E, 0x0F, 0x13);
pub const SUMI_RAISED: Color = Color::from_rgb8(0x17, 0x18, 0x1E);
pub const SUMI_HIGH: Color = Color::from_rgb8(0x22, 0x24, 0x2B);
pub const PAPER: Color = Color::from_rgb8(0xF3, 0xF0, 0xEA);
pub const PAPER_DIM: Color = Color::from_rgb8(0xA3, 0xA1, 0x9B);
pub const VERMILION: Color = Color::from_rgb8(0xF0, 0x48, 0x3E);
pub const DOME_DIM: Color = Color::from_rgb8(0x3A, 0x16, 0x18);
pub const DOME_LINE: Color = Color::from_rgb8(0xA5, 0x44, 0x4A);
pub const BAR_IDLE: Color = Color::from_rgb8(0x2A, 0x2D, 0x36);
pub const ROSE: Color = Color::from_rgb8(0xF5, 0xB8, 0xB0);
pub const SKY: Color = Color::from_rgb8(0x9C, 0xC4, 0xF2);

pub const SPEAKER_PALETTE: [u32; 7] = [0x6FB4EE, 0xB6A0F2, 0xEE93B8, 0xD9C473, 0x77CC9F, 0xF0A06E, 0x7FD0D6];

pub const ALPHA_HAIRLINE: f32 = 0.1;
pub const ALPHA_HAIRLINE_STRONG: f32 = 0.12;
pub const ALPHA_GHOST_HOVER: f32 = 0.1;
pub const ALPHA_PILL_FILL: f32 = 0.07;
pub const ALPHA_DRAG_HANDLE: f32 = 0.22;
pub const ALPHA_SCROLLER: f32 = 0.28;
pub const ALPHA_DANGER_TINT: f32 = 0.16;
pub const RADIUS_WINDOW: f32 = 16.0;
pub const RADIUS_CARD: f32 = 12.0;
pub const RADIUS_PILL: f32 = 999.0;
pub const TYPE_BODY: f32 = 15.0;
pub const TYPE_HEADER: f32 = 13.0;
pub const TYPE_SPEAKER_LABEL: f32 = 12.0;
pub const TYPE_CAPTION: f32 = 11.0;
pub const TYPE_LINE_HEIGHT: f32 = 1.5;

/// Window surface at the given opacity.
pub fn surface_at(alpha: f32) -> Color {
    Color::from_rgba8(0x10, 0x12, 0x18, alpha)
}
