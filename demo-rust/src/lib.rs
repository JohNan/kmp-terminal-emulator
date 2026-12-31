//! Rust FFI Crate for KMP Terminal Emulator (`kmp-terminal-rs`)
//!
//! Provides zero-cost, memory-safe Rust bindings and an idiomatic API
//! over the Kotlin/Native C-ABI export `libterminal_core`.

use std::ffi::c_void;
use std::ptr::NonNull;

/// Returns `true` if the native Kotlin/Native `libterminal_core` library was linked at build time.
#[inline]
pub const fn is_native_linked() -> bool {
    cfg!(kmp_terminal_linked)
}

/// Raw C-ABI function declarations exported by Kotlin/Native `terminal-core`.
#[cfg(kmp_terminal_linked)]
pub mod ffi {
    use std::ffi::c_void;

    extern "C" {
        pub fn terminal_create(
            rows: i32,
            cols: i32,
            max_scrollback: i32,
            osc52_policy_ordinal: i32,
        ) -> *mut c_void;
        pub fn terminal_copy(handle: *mut c_void) -> *mut c_void;
        pub fn terminal_destroy(handle: *mut c_void);
        pub fn terminal_process_bytes(handle: *mut c_void, bytes: *const i8, len: i32);
        pub fn terminal_resize(handle: *mut c_void, rows: i32, cols: i32) -> i32;
        pub fn terminal_clear(handle: *mut c_void);
        pub fn terminal_reset(handle: *mut c_void);
        pub fn terminal_get_rows(handle: *mut c_void) -> i32;
        pub fn terminal_get_cols(handle: *mut c_void) -> i32;
        pub fn terminal_get_cursor_row(handle: *mut c_void) -> i32;
        pub fn terminal_get_cursor_col(handle: *mut c_void) -> i32;
        pub fn terminal_is_cursor_visible(handle: *mut c_void) -> i32;
        pub fn terminal_get_bell_count(handle: *mut c_void) -> i64;
        pub fn terminal_get_clipboard_write_count(handle: *mut c_void) -> i64;
        pub fn terminal_get_scrollback_size(handle: *mut c_void) -> i32;
        pub fn terminal_read_grid(
            handle: *mut c_void,
            out_buffer: *mut i32,
            max_cells: i32,
            palette_ordinal: i32,
        ) -> i32;
        pub fn terminal_extract_selection(
            handle: *mut c_void,
            start_row: i32,
            start_col: i32,
            end_row: i32,
            end_col: i32,
            out_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_get_window_title(
            handle: *mut c_void,
            out_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_get_last_clipboard_write(
            handle: *mut c_void,
            out_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_get_mouse_tracking_mode(handle: *mut c_void) -> i32;
        pub fn terminal_is_sgr_mouse_mode_enabled(handle: *mut c_void) -> i32;
        pub fn terminal_is_sgr_pixels_mouse_mode_enabled(handle: *mut c_void) -> i32;
        pub fn terminal_is_in_band_resize_enabled(handle: *mut c_void) -> i32;
        pub fn terminal_is_visibility_reporting_enabled(handle: *mut c_void) -> i32;
        pub fn terminal_is_visible(handle: *mut c_void) -> i32;
        pub fn terminal_report_visibility_changed(
            handle: *mut c_void,
            visible: i32,
            out_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_read_viewport(
            handle: *mut c_void,
            out_buffer: *mut i32,
            max_cells: i32,
            scrollback_offset: i32,
            palette_ordinal: i32,
        ) -> i32;
        pub fn terminal_get_cursor_shape(handle: *mut c_void) -> i32;
        pub fn terminal_is_cursor_blinking(handle: *mut c_void) -> i32;
        pub fn terminal_is_synchronized_output_enabled(handle: *mut c_void) -> i32;
        pub fn terminal_is_focus_reporting_enabled(handle: *mut c_void) -> i32;
        pub fn terminal_get_kitty_keyboard_flags(handle: *mut c_void) -> i32;
        pub fn terminal_encode_key_event(
            handle: *mut c_void,
            codepoint: i32,
            modifiers: i32,
            event_type_ordinal: i32,
            out_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_get_working_directory(
            handle: *mut c_void,
            out_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_get_last_exit_code(handle: *mut c_void) -> i32;
        pub fn terminal_is_command_running(handle: *mut c_void) -> i32;
        pub fn terminal_extract_last_command_output(
            handle: *mut c_void,
            out_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_drain_response(
            handle: *mut c_void,
            out_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_get_progress_state(handle: *mut c_void) -> i32;
        pub fn terminal_get_progress_value(handle: *mut c_void) -> i32;
        pub fn terminal_is_theme_reporting_enabled(handle: *mut c_void) -> i32;
        pub fn terminal_is_dark_theme(handle: *mut c_void) -> i32;
        pub fn terminal_report_theme_changed(
            handle: *mut c_void,
            is_dark: i32,
            out_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_validate_search_regex(
            pattern: *const i8,
            pattern_len: i32,
            out_error_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_search(
            handle: *mut c_void,
            query: *const i8,
            query_len: i32,
            flags: i32,
            out_matches: *mut i32,
            max_matches: i32,
        ) -> i32;
        pub fn terminal_is_grapheme_clustering_enabled(handle: *mut c_void) -> i32;
        pub fn terminal_get_cell_grapheme(
            handle: *mut c_void,
            row: i32,
            col: i32,
            scrollback_offset: i32,
            out_utf8: *mut i8,
            capacity: i32,
        ) -> i32;
        pub fn terminal_get_dynamic_foreground_rgb(handle: *mut c_void) -> i32;
        pub fn terminal_get_dynamic_background_rgb(handle: *mut c_void) -> i32;
        pub fn terminal_get_dynamic_cursor_rgb(handle: *mut c_void) -> i32;
        pub fn terminal_get_dynamic_palette_rgb(handle: *mut c_void, index: i32) -> i32;
        pub fn terminal_get_effective_palette_rgb(
            handle: *mut c_void,
            index: i32,
            palette_ordinal: i32,
        ) -> i32;
        pub fn terminal_is_row_wrapped(handle: *mut c_void, row: i32) -> i32;
        pub fn terminal_is_scrollback_row_wrapped(
            handle: *mut c_void,
            scrollback_index: i32,
        ) -> i32;
        pub fn terminal_is_line_wrapped(handle: *mut c_void, abs_line: i32) -> i32;
    }
}

/// DECSCUSR cursor shape state reported by the terminal engine.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum CursorShape {
    Block = 0,
    Underline = 1,
    Beam = 2,
}

/// SGR 4:x underline rendering styles per ITU T.416 / modern terminal extensions.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum UnderlineStyle {
    None = 0,
    Single = 1,
    Double = 2,
    Curly = 3,
    Dotted = 4,
    Dashed = 5,
}

/// Security policy for terminal OSC 52 clipboard write operations.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum Osc52Policy {
    /// Prompt user before clipboard write.
    Ask = 0,
    /// Automatically allow all OSC 52 clipboard writes.
    AlwaysAllow = 1,
    /// Silently ignore all OSC 52 clipboard writes.
    AlwaysDeny = 2,
}

/// Predefined color palettes matching Kotlin's `TerminalPalette.PRESETS`.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum Palette {
    AnsiRaw = -1,
    Default = 0,
    SolarizedDark = 1,
    SolarizedLight = 2,
    Monokai = 3,
    Nord = 4,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum MouseTrackingMode {
    None = 0,
    Click = 1,
    CellMotion = 2,
    AllMotion = 3,
}

/// Semantic terminal color decoded when reading with `Palette::AnsiRaw`.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RawColor {
    Default,
    Indexed(u8),
    Rgb(u8, u8, u8),
}

impl RawColor {
    #[inline]
    pub fn from_packed(val: i32) -> Self {
        if val < 0 {
            Self::Default
        } else {
            let tag = (val as u32) >> 24;
            match tag {
                1 | 2 => Self::Indexed((val & 0xFF) as u8),
                _ => {
                    let r = ((val >> 16) & 0xFF) as u8;
                    let g = ((val >> 8) & 0xFF) as u8;
                    let b = (val & 0xFF) as u8;
                    Self::Rgb(r, g, b)
                }
            }
        }
    }
}

/// Bitmask representing cell text formatting styles.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub struct CellAttributes(pub u32);

impl CellAttributes {
    pub const BOLD: u32 = 1 << 0;
    pub const ITALIC: u32 = 1 << 1;
    pub const UNDERLINE: u32 = 1 << 2;
    pub const REVERSE: u32 = 1 << 3;
    pub const DIM: u32 = 1 << 4;
    pub const BLINK: u32 = 1 << 5;
    pub const STRIKETHROUGH: u32 = 1 << 6;
    pub const OVERLINE: u32 = 1 << 7;
    pub const CONCEAL: u32 = 1 << 8;
    pub const ROW_WRAPPED: u32 = 1 << 9;
    pub const WIDE_CHAR: u32 = 1 << 10;
    pub const WIDE_SPACER: u32 = 1 << 11;
    pub const UNDERLINE_STYLE_SHIFT: u32 = 12;
    pub const UNDERLINE_STYLE_MASK: u32 = 0x7 << 12;
    pub const HAS_EXTRA_CLUSTER: u32 = 1 << 15;

    #[inline]
    pub fn bold(&self) -> bool {
        (self.0 & Self::BOLD) != 0
    }

    #[inline]
    pub fn italic(&self) -> bool {
        (self.0 & Self::ITALIC) != 0
    }

    #[inline]
    pub fn underline(&self) -> bool {
        (self.0 & Self::UNDERLINE) != 0
    }

    #[inline]
    pub fn reverse(&self) -> bool {
        (self.0 & Self::REVERSE) != 0
    }

    #[inline]
    pub fn dim(&self) -> bool {
        (self.0 & Self::DIM) != 0
    }

    #[inline]
    pub fn blink(&self) -> bool {
        (self.0 & Self::BLINK) != 0
    }

    #[inline]
    pub fn strikethrough(&self) -> bool {
        (self.0 & Self::STRIKETHROUGH) != 0
    }

    #[inline]
    pub fn overline(&self) -> bool {
        (self.0 & Self::OVERLINE) != 0
    }

    #[inline]
    pub fn conceal(&self) -> bool {
        (self.0 & Self::CONCEAL) != 0
    }

    #[inline]
    pub fn row_wrapped(&self) -> bool {
        (self.0 & Self::ROW_WRAPPED) != 0
    }

    #[inline]
    pub fn wide_char(&self) -> bool {
        (self.0 & Self::WIDE_CHAR) != 0
    }

    #[inline]
    pub fn wide_spacer(&self) -> bool {
        (self.0 & Self::WIDE_SPACER) != 0
    }

    #[inline]
    pub fn underline_style(&self) -> UnderlineStyle {
        match (self.0 & Self::UNDERLINE_STYLE_MASK) >> Self::UNDERLINE_STYLE_SHIFT {
            1 => UnderlineStyle::Single,
            2 => UnderlineStyle::Double,
            3 => UnderlineStyle::Curly,
            4 => UnderlineStyle::Dotted,
            5 => UnderlineStyle::Dashed,
            _ => UnderlineStyle::None,
        }
    }

    #[inline]
    pub fn has_extra_cluster(&self) -> bool {
        (self.0 & Self::HAS_EXTRA_CLUSTER) != 0
    }
}

/// Progress indicator states defined by OSC 9;4.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum ProgressState {
    Normal = 1,
    Error = 2,
    Indeterminate = 3,
    Paused = 4,
}

/// Active OSC 9;4 progress state and optional percentage (`0..=100`).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct TerminalProgress {
    pub state: ProgressState,
    pub progress: Option<u8>,
}

/// Options controlling find-in-terminal search matching behavior.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct SearchOptions {
    pub ignore_case: bool,
    pub use_regex: bool,
    pub whole_word: bool,
}

impl Default for SearchOptions {
    fn default() -> Self {
        Self {
            ignore_case: true,
            use_regex: false,
            whole_word: false,
        }
    }
}

/// Text match coordinate boundaries within the terminal buffer (0-indexed).
#[repr(C)]
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub struct SearchMatch {
    pub start_row: i32,
    pub start_col: i32,
    pub end_row: i32,
    pub end_col: i32,
}

const _: () =
    assert!(std::mem::size_of::<SearchMatch>() == 16 && std::mem::align_of::<SearchMatch>() == 4);

/// Validates a regex search pattern using the Kotlin/Native regex engine.
#[cfg(kmp_terminal_linked)]
pub fn validate_search_regex(pattern: &str) -> Result<(), String> {
    if pattern.is_empty() {
        return Ok(());
    }
    let pat_len = pattern.len().min(i32::MAX as usize) as i32;
    let mut initial_buf = [0u8; 256];
    let len = unsafe {
        ffi::terminal_validate_search_regex(
            pattern.as_ptr() as *const i8,
            pat_len,
            initial_buf.as_mut_ptr() as *mut i8,
            initial_buf.len() as i32,
        )
    };
    if len < 0 {
        return Ok(());
    }
    if len == 0 {
        return Err(String::new());
    }
    let ulen = len as usize;
    if ulen <= initial_buf.len() {
        return Err(String::from_utf8_lossy(&initial_buf[..ulen]).into_owned());
    }
    let mut buf = vec![0u8; ulen];
    let written = unsafe {
        ffi::terminal_validate_search_regex(
            pattern.as_ptr() as *const i8,
            pat_len,
            buf.as_mut_ptr() as *mut i8,
            buf.len() as i32,
        )
    };
    if written < 0 {
        return Ok(());
    }
    buf.truncate(written as usize);
    Err(String::from_utf8_lossy(&buf).into_owned())
}

/// Stub regex validation when native library is not linked.
#[cfg(not(kmp_terminal_linked))]
pub fn validate_search_regex(_pattern: &str) -> Result<(), String> {
    Ok(())
}

/// Packed cell format directly compatible with `terminal_read_grid` (4 x `i32` = 16 bytes).
#[repr(C)]
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct PackedCell {
    /// Unicode codepoint (e.g. 32 for space, 65 for 'A').
    pub codepoint: i32,
    /// Effective foreground 24-bit RGB (0xRRGGBB).
    pub fg_rgb: i32,
    /// Effective background 24-bit RGB (0xRRGGBB, or -1 for transparent default).
    pub bg_rgb: i32,
    /// Attribute bitmask flags.
    pub attributes: i32,
}

const _: () =
    assert!(std::mem::size_of::<PackedCell>() == 16 && std::mem::align_of::<PackedCell>() == 4);

impl Default for PackedCell {
    #[inline]
    fn default() -> Self {
        Self {
            codepoint: ' ' as i32,
            fg_rgb: 0,
            bg_rgb: -1,
            attributes: 0,
        }
    }
}

impl PackedCell {
    /// Returns the character glyph, or space if null/non-unicode.
    #[inline]
    pub fn ch(&self) -> char {
        if self.codepoint > 0 {
            std::char::from_u32(self.codepoint as u32).unwrap_or(' ')
        } else {
            ' '
        }
    }

    /// Decodes the attribute bitmask into structured flags.
    #[inline]
    pub fn attrs(&self) -> CellAttributes {
        CellAttributes(self.attributes as u32)
    }

    /// Returns decoded foreground semantic color.
    #[inline]
    pub fn fg_raw(&self) -> RawColor {
        RawColor::from_packed(self.fg_rgb)
    }

    /// Returns decoded background semantic color.
    #[inline]
    pub fn bg_raw(&self) -> RawColor {
        RawColor::from_packed(self.bg_rgb)
    }

    /// Returns the character glyph, or empty string if wide spacer cell.
    #[inline]
    pub fn glyph(&self) -> String {
        if self.attrs().wide_spacer() {
            String::new()
        } else {
            self.ch().to_string()
        }
    }
}

/// Safe wrapper around a Kotlin/Native `TerminalEmulator` handle.
pub struct Terminal {
    #[allow(dead_code)]
    handle: NonNull<c_void>,
}

unsafe impl Send for Terminal {}

#[cfg(kmp_terminal_linked)]
impl Terminal {
    /// Creates a new terminal emulator with standard scrollback (1000) and `Osc52Policy::AlwaysAllow`.
    pub fn new(rows: i32, cols: i32) -> Self {
        Self::with_config(rows, cols, 1000, Osc52Policy::AlwaysAllow)
    }

    /// Creates a new terminal emulator with custom dimensions, scrollback, and OSC 52 policy.
    pub fn with_config(
        rows: i32,
        cols: i32,
        max_scrollback: i32,
        osc52_policy: Osc52Policy,
    ) -> Self {
        let raw = unsafe { ffi::terminal_create(rows, cols, max_scrollback, osc52_policy as i32) };
        let handle = NonNull::new(raw).expect("terminal_create returned null handle");
        Terminal { handle }
    }

    /// Processes raw terminal input bytes through the ANSI state machine.
    pub fn process_bytes(&mut self, data: &[u8]) {
        if data.is_empty() {
            return;
        }
        unsafe {
            ffi::terminal_process_bytes(
                self.handle.as_ptr(),
                data.as_ptr() as *const i8,
                data.len().min(i32::MAX as usize) as i32,
            );
        }
    }

    /// Convenience helper to feed a UTF-8 string into the terminal emulator.
    pub fn process_str(&mut self, text: &str) {
        self.process_bytes(text.as_bytes());
    }

    /// Resizes the terminal grid to new rows and cols.
    pub fn resize(&mut self, rows: i32, cols: i32) -> bool {
        let res = unsafe { ffi::terminal_resize(self.handle.as_ptr(), rows, cols) };
        res != 0
    }

    /// Clears the terminal screen buffer.
    pub fn clear(&mut self) {
        unsafe { ffi::terminal_clear(self.handle.as_ptr()) };
    }

    /// Resets terminal cursor, attributes, and screen buffer to defaults.
    pub fn reset(&mut self) {
        unsafe { ffi::terminal_reset(self.handle.as_ptr()) };
    }

    /// Returns the current number of rows.
    pub fn rows(&self) -> i32 {
        unsafe { ffi::terminal_get_rows(self.handle.as_ptr()) }
    }

    /// Returns the current number of columns.
    pub fn cols(&self) -> i32 {
        unsafe { ffi::terminal_get_cols(self.handle.as_ptr()) }
    }

    /// Returns the cursor position as `(row, col)`.
    pub fn cursor_pos(&self) -> (i32, i32) {
        unsafe {
            let r = ffi::terminal_get_cursor_row(self.handle.as_ptr());
            let c = ffi::terminal_get_cursor_col(self.handle.as_ptr());
            (r, c)
        }
    }

    /// Returns whether the terminal cursor is currently visible.
    pub fn cursor_visible(&self) -> bool {
        unsafe { ffi::terminal_is_cursor_visible(self.handle.as_ptr()) != 0 }
    }

    /// Returns the active mouse tracking mode.
    pub fn mouse_tracking_mode(&self) -> MouseTrackingMode {
        let mode = unsafe { ffi::terminal_get_mouse_tracking_mode(self.handle.as_ptr()) };
        match mode {
            1 => MouseTrackingMode::Click,
            2 => MouseTrackingMode::CellMotion,
            3 => MouseTrackingMode::AllMotion,
            _ => MouseTrackingMode::None,
        }
    }

    /// Returns whether SGR 1006 extended mouse coordinate encoding is enabled.
    pub fn sgr_mouse_mode(&self) -> bool {
        unsafe { ffi::terminal_is_sgr_mouse_mode_enabled(self.handle.as_ptr()) != 0 }
    }

    /// Returns whether SGR-Pixels 1016 mouse coordinate encoding is enabled.
    pub fn sgr_pixels_mouse_mode(&self) -> bool {
        unsafe { ffi::terminal_is_sgr_pixels_mouse_mode_enabled(self.handle.as_ptr()) != 0 }
    }

    /// Returns whether DEC mode 2048 in-band resize notifications are enabled.
    pub fn in_band_resize_enabled(&self) -> bool {
        unsafe { ffi::terminal_is_in_band_resize_enabled(self.handle.as_ptr()) != 0 }
    }

    /// Returns whether DEC mode 2033 visibility reporting is enabled.
    pub fn visibility_reporting_enabled(&self) -> bool {
        unsafe { ffi::terminal_is_visibility_reporting_enabled(self.handle.as_ptr()) != 0 }
    }

    /// Returns whether the terminal is currently marked visible.
    pub fn is_visible(&self) -> bool {
        unsafe { ffi::terminal_is_visible(self.handle.as_ptr()) != 0 }
    }

    /// Updates terminal visibility state and returns the DSR 2033 notification sequence if enabled.
    pub fn report_visibility_changed(&mut self, visible: bool) -> Option<String> {
        let mut buf = [0u8; 32];
        let len = unsafe {
            ffi::terminal_report_visibility_changed(
                self.handle.as_ptr(),
                i32::from(visible),
                buf.as_mut_ptr() as *mut i8,
                buf.len() as i32,
            )
        };
        if len < 0 {
            return None;
        }
        let count = (len as usize).min(buf.len());
        Some(String::from_utf8_lossy(&buf[..count]).into_owned())
    }

    /// Returns the total number of BEL (ASCII 7) events received.
    pub fn bell_count(&self) -> i64 {
        unsafe { ffi::terminal_get_bell_count(self.handle.as_ptr()) }
    }

    /// Returns the total number of OSC 52 clipboard write events received.
    pub fn clipboard_write_count(&self) -> i64 {
        unsafe { ffi::terminal_get_clipboard_write_count(self.handle.as_ptr()) }
    }

    /// Returns the number of lines currently stored in the scrollback history buffer.
    pub fn scrollback_size(&self) -> i32 {
        unsafe { ffi::terminal_get_scrollback_size(self.handle.as_ptr()) }
    }

    /// Reads grid cells directly into a pre-allocated slice without any heap allocation.
    ///
    /// Returns the number of cells populated.
    pub fn read_grid_into(&self, out: &mut [PackedCell], palette: Palette) -> usize {
        if out.is_empty() {
            return 0;
        }
        let res = unsafe {
            ffi::terminal_read_grid(
                self.handle.as_ptr(),
                out.as_mut_ptr() as *mut i32,
                out.len().min(i32::MAX as usize) as i32,
                palette as i32,
            )
        };
        if res < 0 {
            0
        } else {
            res as usize
        }
    }

    /// Convenience method to allocate and read all screen grid cells for the given palette.
    pub fn read_grid(&self, palette: Palette) -> Vec<PackedCell> {
        let total = (self.rows() * self.cols()).max(0) as usize;
        let mut buf = vec![
            PackedCell {
                codepoint: ' ' as i32,
                fg_rgb: 0,
                bg_rgb: -1,
                attributes: 0,
            };
            total
        ];
        let count = self.read_grid_into(&mut buf, palette);
        buf.truncate(count);
        buf
    }

    /// Reads viewport cells with optional scrollback offset directly into a pre-allocated slice.
    ///
    /// Returns the number of cells populated.
    pub fn read_viewport_into(
        &self,
        out: &mut [PackedCell],
        scrollback_offset: usize,
        palette: Palette,
    ) -> usize {
        if out.is_empty() {
            return 0;
        }
        let res = unsafe {
            ffi::terminal_read_viewport(
                self.handle.as_ptr(),
                out.as_mut_ptr() as *mut i32,
                out.len().min(i32::MAX as usize) as i32,
                scrollback_offset.min(i32::MAX as usize) as i32,
                palette as i32,
            )
        };
        if res < 0 {
            0
        } else {
            res as usize
        }
    }

    /// Convenience method to allocate and read viewport grid cells with optional scrollback offset.
    pub fn read_viewport(&self, scrollback_offset: usize, palette: Palette) -> Vec<PackedCell> {
        let total = (self.rows() * self.cols()).max(0) as usize;
        let mut buf = vec![
            PackedCell {
                codepoint: ' ' as i32,
                fg_rgb: 0,
                bg_rgb: -1,
                attributes: 0,
            };
            total
        ];
        let count = self.read_viewport_into(&mut buf, scrollback_offset, palette);
        buf.truncate(count);
        buf
    }

    fn read_ffi_string<F>(&self, mut reader: F) -> Option<String>
    where
        F: FnMut(*mut i8, i32) -> i32,
    {
        let mut initial_buf = [0u8; 256];
        let len = reader(
            initial_buf.as_mut_ptr() as *mut i8,
            initial_buf.len() as i32,
        );
        if len < 0 {
            return None;
        }
        if len == 0 {
            return Some(String::new());
        }
        let ulen = len as usize;
        if ulen <= initial_buf.len() {
            return Some(
                String::from_utf8(initial_buf[..ulen].to_vec())
                    .unwrap_or_else(|e| String::from_utf8_lossy(e.as_bytes()).into_owned()),
            );
        }
        let mut buf = vec![0u8; ulen];
        let written = reader(buf.as_mut_ptr() as *mut i8, buf.len() as i32);
        if written < 0 {
            return None;
        }
        buf.truncate(written as usize);
        Some(
            String::from_utf8(buf)
                .unwrap_or_else(|e| String::from_utf8_lossy(e.as_bytes()).into_owned()),
        )
    }

    /// Extracts text from the terminal within the given selection range.
    pub fn extract_selection(
        &self,
        start_row: i32,
        start_col: i32,
        end_row: i32,
        end_col: i32,
    ) -> String {
        let handle = self.handle.as_ptr();
        self.read_ffi_string(|ptr, cap| unsafe {
            ffi::terminal_extract_selection(
                handle, start_row, start_col, end_row, end_col, ptr, cap,
            )
        })
        .unwrap_or_default()
    }

    /// Returns the window title if set via ANSI sequence (OSC 0 or OSC 2), or `None`.
    pub fn window_title(&self) -> Option<String> {
        let handle = self.handle.as_ptr();
        self.read_ffi_string(|ptr, cap| unsafe { ffi::terminal_get_window_title(handle, ptr, cap) })
    }

    /// Returns the payload of the most recent OSC 52 clipboard write, or `None`.
    pub fn last_clipboard_write(&self) -> Option<String> {
        let handle = self.handle.as_ptr();
        self.read_ffi_string(|ptr, cap| unsafe {
            ffi::terminal_get_last_clipboard_write(handle, ptr, cap)
        })
    }

    /// Returns the active cursor shape (Block, Underline, Beam).
    pub fn cursor_shape(&self) -> CursorShape {
        let shape = unsafe { ffi::terminal_get_cursor_shape(self.handle.as_ptr()) };
        match shape {
            1 => CursorShape::Underline,
            2 => CursorShape::Beam,
            _ => CursorShape::Block,
        }
    }

    /// Returns whether cursor blinking is active.
    pub fn cursor_blinking(&self) -> bool {
        unsafe { ffi::terminal_is_cursor_blinking(self.handle.as_ptr()) != 0 }
    }

    /// Returns whether synchronized output mode (DEC mode 2026) is active.
    pub fn synchronized_output(&self) -> bool {
        unsafe { ffi::terminal_is_synchronized_output_enabled(self.handle.as_ptr()) != 0 }
    }

    /// Returns whether focus reporting mode (DEC mode 1004) is active.
    pub fn focus_reporting(&self) -> bool {
        unsafe { ffi::terminal_is_focus_reporting_enabled(self.handle.as_ptr()) != 0 }
    }

    /// Returns the active Kitty keyboard protocol progressive enhancement flags.
    pub fn kitty_keyboard_flags(&self) -> i32 {
        unsafe { ffi::terminal_get_kitty_keyboard_flags(self.handle.as_ptr()) }
    }

    /// Encodes a keyboard event using the active Kitty keyboard flags of the terminal.
    pub fn encode_key_event(&self, codepoint: i32, modifiers: i32, event_type: i32) -> String {
        let handle = self.handle.as_ptr();
        self.read_ffi_string(|ptr, cap| unsafe {
            ffi::terminal_encode_key_event(handle, codepoint, modifiers, event_type, ptr, cap)
        })
        .unwrap_or_default()
    }

    /// Returns the current working directory set via OSC 7, or None.
    pub fn working_directory(&self) -> Option<String> {
        let handle = self.handle.as_ptr();
        self.read_ffi_string(|ptr, cap| unsafe {
            ffi::terminal_get_working_directory(handle, ptr, cap)
        })
    }

    /// Returns the last semantic command exit code set via OSC 133 D, or None if no command has completed.
    pub fn last_exit_code(&self) -> Option<i32> {
        let code = unsafe { ffi::terminal_get_last_exit_code(self.handle.as_ptr()) };
        if code < 0 {
            None
        } else {
            Some(code)
        }
    }

    /// Returns whether a semantic command is currently running between OSC 133 C and OSC 133 D.
    pub fn is_command_running(&self) -> bool {
        unsafe { ffi::terminal_is_command_running(self.handle.as_ptr()) != 0 }
    }

    /// Extracts the text output of the most recent semantic command between OSC 133 C and OSC 133 D, or None.
    pub fn extract_last_command_output(&self) -> Option<String> {
        let handle = self.handle.as_ptr();
        self.read_ffi_string(|ptr, cap| unsafe {
            ffi::terminal_extract_last_command_output(handle, ptr, cap)
        })
    }

    /// Drains any pending terminal responses (e.g. Kitty keyboard queries, device attribute responses), or None.
    pub fn drain_response(&mut self) -> Option<String> {
        let handle = self.handle.as_ptr();
        self.read_ffi_string(|ptr, cap| unsafe { ffi::terminal_drain_response(handle, ptr, cap) })
    }

    /// Returns the active OSC 9;4 progress state and optional percentage, or `None` if cleared.
    pub fn progress(&self) -> Option<TerminalProgress> {
        let state = match unsafe { ffi::terminal_get_progress_state(self.handle.as_ptr()) } {
            1 => ProgressState::Normal,
            2 => ProgressState::Error,
            3 => ProgressState::Indeterminate,
            4 => ProgressState::Paused,
            _ => return None,
        };
        let value = unsafe { ffi::terminal_get_progress_value(self.handle.as_ptr()) };
        let progress = if (0..=100).contains(&value) {
            Some(value as u8)
        } else {
            None
        };
        Some(TerminalProgress { state, progress })
    }

    /// Returns whether DEC mode 2031 theme reporting is enabled.
    pub fn theme_reporting_enabled(&self) -> bool {
        unsafe { ffi::terminal_is_theme_reporting_enabled(self.handle.as_ptr()) != 0 }
    }

    /// Returns whether the terminal is currently in dark theme mode.
    pub fn is_dark_theme(&self) -> bool {
        unsafe { ffi::terminal_is_dark_theme(self.handle.as_ptr()) != 0 }
    }

    /// Updates theme polarity and returns the DSR 2031 notification sequence if theme reporting is enabled.
    pub fn report_theme_changed(&mut self, is_dark: bool) -> Option<String> {
        let mut buf = [0u8; 32];
        let len = unsafe {
            ffi::terminal_report_theme_changed(
                self.handle.as_ptr(),
                i32::from(is_dark),
                buf.as_mut_ptr() as *mut i8,
                buf.len() as i32,
            )
        };
        if len < 0 {
            return None;
        }
        let count = (len as usize).min(buf.len());
        Some(String::from_utf8_lossy(&buf[..count]).into_owned())
    }

    /// Searches visible rows and scrollback using the provided [SearchOptions].
    pub fn search(&self, query: &str, options: SearchOptions) -> Result<Vec<SearchMatch>, String> {
        if options.use_regex {
            validate_search_regex(query)?;
        }
        if query.is_empty() {
            return Ok(Vec::new());
        }
        let flags = i32::from(options.ignore_case)
            | (i32::from(options.use_regex) << 1)
            | (i32::from(options.whole_word) << 2);
        let q_len = query.len().min(i32::MAX as usize) as i32;
        let mut buf = vec![SearchMatch::default(); 64];
        let total = unsafe {
            ffi::terminal_search(
                self.handle.as_ptr(),
                query.as_ptr() as *const i8,
                q_len,
                flags,
                buf.as_mut_ptr() as *mut i32,
                buf.len() as i32,
            )
        };
        if total < 0 {
            return Err("Invalid regular expression".to_string());
        }
        let total_usize = total as usize;
        if total_usize > buf.len() {
            buf.resize(total_usize, SearchMatch::default());
            let written = unsafe {
                ffi::terminal_search(
                    self.handle.as_ptr(),
                    query.as_ptr() as *const i8,
                    q_len,
                    flags,
                    buf.as_mut_ptr() as *mut i32,
                    buf.len() as i32,
                )
            };
            if written < 0 {
                return Err("Invalid regular expression".to_string());
            }
            buf.truncate((written as usize).min(total_usize));
        } else {
            buf.truncate(total_usize);
        }
        Ok(buf)
    }

    /// Returns whether DEC mode 2027 grapheme clustering is enabled.
    pub fn grapheme_clustering_enabled(&self) -> bool {
        unsafe { ffi::terminal_is_grapheme_clustering_enabled(self.handle.as_ptr()) != 0 }
    }

    /// Extracts the full UTF-8 grapheme cluster at `(row, col)` on the active screen.
    pub fn cell_grapheme(&self, row: i32, col: i32) -> Option<String> {
        self.viewport_cell_grapheme(row, col, 0)
    }

    /// Extracts the full UTF-8 grapheme cluster at `(row, col)` in the scrolled viewport.
    pub fn viewport_cell_grapheme(
        &self,
        row: i32,
        col: i32,
        scrollback_offset: usize,
    ) -> Option<String> {
        let handle = self.handle.as_ptr();
        let offset = scrollback_offset.min(i32::MAX as usize) as i32;
        self.read_ffi_string(|ptr, cap| unsafe {
            ffi::terminal_get_cell_grapheme(handle, row, col, offset, ptr, cap)
        })
    }

    /// Returns the OSC 10 dynamic foreground override RGB, or `None` if unset.
    pub fn dynamic_foreground_rgb(&self) -> Option<u32> {
        let rgb = unsafe { ffi::terminal_get_dynamic_foreground_rgb(self.handle.as_ptr()) };
        if rgb < 0 {
            None
        } else {
            Some(rgb as u32)
        }
    }

    /// Returns the OSC 11 dynamic background override RGB, or `None` if unset.
    pub fn dynamic_background_rgb(&self) -> Option<u32> {
        let rgb = unsafe { ffi::terminal_get_dynamic_background_rgb(self.handle.as_ptr()) };
        if rgb < 0 {
            None
        } else {
            Some(rgb as u32)
        }
    }

    /// Returns the OSC 12 dynamic cursor override RGB, or `None` if unset.
    pub fn dynamic_cursor_rgb(&self) -> Option<u32> {
        let rgb = unsafe { ffi::terminal_get_dynamic_cursor_rgb(self.handle.as_ptr()) };
        if rgb < 0 {
            None
        } else {
            Some(rgb as u32)
        }
    }

    /// Returns the OSC 4 dynamic palette override RGB for `index`, or `None` if unset.
    pub fn dynamic_palette_rgb(&self, index: u8) -> Option<u32> {
        let rgb =
            unsafe { ffi::terminal_get_dynamic_palette_rgb(self.handle.as_ptr(), index as i32) };
        if rgb < 0 {
            None
        } else {
            Some(rgb as u32)
        }
    }

    /// Resolves the effective 24-bit RGB color for palette `index` under `palette`, applying any OSC 4 override.
    pub fn effective_palette_rgb(&self, index: u8, palette: Palette) -> u32 {
        let rgb = unsafe {
            ffi::terminal_get_effective_palette_rgb(
                self.handle.as_ptr(),
                index as i32,
                palette as i32,
            )
        };
        if rgb < 0 {
            0
        } else {
            rgb as u32
        }
    }

    /// Returns whether the active screen row at `row` soft-wrapped into the next row.
    pub fn is_row_wrapped(&self, row: i32) -> bool {
        unsafe { ffi::terminal_is_row_wrapped(self.handle.as_ptr(), row) != 0 }
    }

    /// Returns whether the scrollback row at `scrollback_index` soft-wrapped into the next row.
    pub fn is_scrollback_row_wrapped(&self, scrollback_index: i32) -> bool {
        unsafe {
            ffi::terminal_is_scrollback_row_wrapped(self.handle.as_ptr(), scrollback_index) != 0
        }
    }

    /// Returns whether the absolute buffer line `abs_line` soft-wrapped into the next row.
    pub fn is_line_wrapped(&self, abs_line: i32) -> bool {
        unsafe { ffi::terminal_is_line_wrapped(self.handle.as_ptr(), abs_line) != 0 }
    }
}

#[cfg(kmp_terminal_linked)]
impl Clone for Terminal {
    fn clone(&self) -> Self {
        let raw = unsafe { ffi::terminal_copy(self.handle.as_ptr()) };
        let handle = NonNull::new(raw).expect("terminal_copy returned null handle");
        Terminal { handle }
    }
}

#[cfg(kmp_terminal_linked)]
impl Drop for Terminal {
    fn drop(&mut self) {
        unsafe {
            ffi::terminal_destroy(self.handle.as_ptr());
        }
    }
}

#[cfg(not(kmp_terminal_linked))]
impl Terminal {
    /// Creates a stub terminal emulator when native library is not linked.
    pub fn new(_rows: i32, _cols: i32) -> Self {
        Terminal {
            handle: NonNull::dangling(),
        }
    }

    /// Creates a stub terminal emulator when native library is not linked.
    pub fn with_config(
        _rows: i32,
        _cols: i32,
        _max_scrollback: i32,
        _osc52_policy: Osc52Policy,
    ) -> Self {
        Terminal {
            handle: NonNull::dangling(),
        }
    }

    /// No-op in stub mode.
    pub fn process_bytes(&mut self, _data: &[u8]) {}

    /// No-op in stub mode.
    pub fn process_str(&mut self, _text: &str) {}

    /// Stub resize returning true.
    pub fn resize(&mut self, _rows: i32, _cols: i32) -> bool {
        true
    }

    /// No-op in stub mode.
    pub fn clear(&mut self) {}

    /// No-op in stub mode.
    pub fn reset(&mut self) {}

    /// Returns default rows (24) in stub mode.
    pub fn rows(&self) -> i32 {
        24
    }

    /// Returns default cols (80) in stub mode.
    pub fn cols(&self) -> i32 {
        80
    }

    /// Returns cursor position (0, 0) in stub mode.
    pub fn cursor_pos(&self) -> (i32, i32) {
        (0, 0)
    }

    /// Returns cursor visibility (true) in stub mode.
    pub fn cursor_visible(&self) -> bool {
        true
    }

    /// Returns default mouse tracking mode (None) in stub mode.
    pub fn mouse_tracking_mode(&self) -> MouseTrackingMode {
        MouseTrackingMode::None
    }

    /// Returns SGR mouse mode (false) in stub mode.
    pub fn sgr_mouse_mode(&self) -> bool {
        false
    }

    /// Returns SGR-Pixels mouse mode (false) in stub mode.
    pub fn sgr_pixels_mouse_mode(&self) -> bool {
        false
    }

    /// Returns in-band resize mode (false) in stub mode.
    pub fn in_band_resize_enabled(&self) -> bool {
        false
    }

    /// Returns visibility reporting mode (false) in stub mode.
    pub fn visibility_reporting_enabled(&self) -> bool {
        false
    }

    /// Returns true in stub mode.
    pub fn is_visible(&self) -> bool {
        true
    }

    /// Returns None in stub mode.
    pub fn report_visibility_changed(&mut self, _visible: bool) -> Option<String> {
        None
    }

    /// Returns bell count (0) in stub mode.
    pub fn bell_count(&self) -> i64 {
        0
    }

    /// Returns clipboard write count (0) in stub mode.
    pub fn clipboard_write_count(&self) -> i64 {
        0
    }

    /// Returns scrollback size (0) in stub mode.
    pub fn scrollback_size(&self) -> i32 {
        0
    }

    /// Returns 0 populated cells in stub mode.
    pub fn read_grid_into(&self, _out: &mut [PackedCell], _palette: Palette) -> usize {
        0
    }

    /// Returns empty grid vector in stub mode.
    pub fn read_grid(&self, _palette: Palette) -> Vec<PackedCell> {
        Vec::new()
    }

    /// Returns 0 populated cells in stub mode.
    pub fn read_viewport_into(
        &self,
        _out: &mut [PackedCell],
        _scrollback_offset: usize,
        _palette: Palette,
    ) -> usize {
        0
    }

    /// Returns empty viewport vector in stub mode.
    pub fn read_viewport(&self, _scrollback_offset: usize, _palette: Palette) -> Vec<PackedCell> {
        Vec::new()
    }

    /// Returns empty selection string in stub mode.
    pub fn extract_selection(
        &self,
        _start_row: i32,
        _start_col: i32,
        _end_row: i32,
        _end_col: i32,
    ) -> String {
        String::new()
    }

    /// Returns None in stub mode.
    pub fn window_title(&self) -> Option<String> {
        None
    }

    /// Returns None in stub mode.
    pub fn last_clipboard_write(&self) -> Option<String> {
        None
    }

    /// Returns default cursor shape (Block) in stub mode.
    pub fn cursor_shape(&self) -> CursorShape {
        CursorShape::Block
    }

    /// Returns cursor blinking (false) in stub mode.
    pub fn cursor_blinking(&self) -> bool {
        false
    }

    /// Returns synchronized output (false) in stub mode.
    pub fn synchronized_output(&self) -> bool {
        false
    }

    /// Returns focus reporting (false) in stub mode.
    pub fn focus_reporting(&self) -> bool {
        false
    }

    /// Returns 0 in stub mode.
    pub fn kitty_keyboard_flags(&self) -> i32 {
        0
    }

    /// Returns empty string in stub mode.
    pub fn encode_key_event(&self, _codepoint: i32, _modifiers: i32, _event_type: i32) -> String {
        String::new()
    }

    /// Returns None in stub mode.
    pub fn working_directory(&self) -> Option<String> {
        None
    }

    /// Returns None in stub mode.
    pub fn last_exit_code(&self) -> Option<i32> {
        None
    }

    /// Returns false in stub mode.
    pub fn is_command_running(&self) -> bool {
        false
    }

    /// Returns None in stub mode.
    pub fn extract_last_command_output(&self) -> Option<String> {
        None
    }

    /// Returns None in stub mode.
    pub fn drain_response(&mut self) -> Option<String> {
        None
    }

    /// Returns None in stub mode.
    pub fn progress(&self) -> Option<TerminalProgress> {
        None
    }

    /// Returns false in stub mode.
    pub fn theme_reporting_enabled(&self) -> bool {
        false
    }

    /// Returns true in stub mode.
    pub fn is_dark_theme(&self) -> bool {
        true
    }

    /// Returns None in stub mode.
    pub fn report_theme_changed(&mut self, _is_dark: bool) -> Option<String> {
        None
    }

    /// Returns empty results in stub mode.
    pub fn search(&self, _query: &str, _options: SearchOptions) -> Result<Vec<SearchMatch>, String> {
        Ok(Vec::new())
    }

    /// Returns true in stub mode.
    pub fn grapheme_clustering_enabled(&self) -> bool {
        true
    }

    /// Returns None in stub mode.
    pub fn cell_grapheme(&self, row: i32, col: i32) -> Option<String> {
        self.viewport_cell_grapheme(row, col, 0)
    }

    /// Returns None in stub mode.
    pub fn viewport_cell_grapheme(
        &self,
        _row: i32,
        _col: i32,
        _scrollback_offset: usize,
    ) -> Option<String> {
        None
    }

    /// Returns None in stub mode.
    pub fn dynamic_foreground_rgb(&self) -> Option<u32> {
        None
    }

    /// Returns None in stub mode.
    pub fn dynamic_background_rgb(&self) -> Option<u32> {
        None
    }

    /// Returns None in stub mode.
    pub fn dynamic_cursor_rgb(&self) -> Option<u32> {
        None
    }

    /// Returns None in stub mode.
    pub fn dynamic_palette_rgb(&self, _index: u8) -> Option<u32> {
        None
    }

    /// Returns 0 in stub mode.
    pub fn effective_palette_rgb(&self, _index: u8, _palette: Palette) -> u32 {
        0
    }

    /// Returns false in stub mode.
    pub fn is_row_wrapped(&self, _row: i32) -> bool {
        false
    }

    /// Returns false in stub mode.
    pub fn is_scrollback_row_wrapped(&self, _scrollback_index: i32) -> bool {
        false
    }

    /// Returns false in stub mode.
    pub fn is_line_wrapped(&self, _abs_line: i32) -> bool {
        false
    }
}

#[cfg(not(kmp_terminal_linked))]
impl Clone for Terminal {
    fn clone(&self) -> Self {
        Terminal {
            handle: NonNull::dangling(),
        }
    }
}

#[cfg(not(kmp_terminal_linked))]
impl Drop for Terminal {
    fn drop(&mut self) {}
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_is_native_linked() {
        assert_eq!(is_native_linked(), cfg!(kmp_terminal_linked));
        #[cfg(kmp_terminal_linked)]
        assert!(is_native_linked());
    }

    #[test]
    fn test_attributes_bitmask_helpers() {
        let attrs = CellAttributes(
            CellAttributes::BOLD
                | CellAttributes::ITALIC
                | CellAttributes::UNDERLINE
                | CellAttributes::REVERSE
                | CellAttributes::DIM
                | CellAttributes::BLINK
                | CellAttributes::STRIKETHROUGH
                | CellAttributes::OVERLINE
                | CellAttributes::CONCEAL
                | CellAttributes::ROW_WRAPPED,
        );

        assert!(attrs.bold());
        assert!(attrs.italic());
        assert!(attrs.underline());
        assert!(attrs.reverse());
        assert!(attrs.dim());
        assert!(attrs.blink());
        assert!(attrs.strikethrough());
        assert!(attrs.overline());
        assert!(attrs.conceal());
        assert!(attrs.row_wrapped());

        let clean = CellAttributes(0);
        assert!(!clean.bold());
        assert!(!clean.italic());
        assert!(!clean.underline());
        assert!(!clean.reverse());
        assert!(!clean.dim());
        assert!(!clean.blink());
        assert!(!clean.strikethrough());
        assert!(!clean.overline());
        assert!(!clean.conceal());
        assert!(!clean.row_wrapped());

        let cell = PackedCell {
            codepoint: 'Z' as i32,
            fg_rgb: 0xFFFFFF,
            bg_rgb: 0x000000,
            attributes: CellAttributes::BOLD as i32,
        };
        assert_eq!(cell.ch(), 'Z');
        assert!(cell.attrs().bold());
    }

    #[test]
    fn test_creation_dimensions_cursor() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(24, 80);
        assert_eq!(term.rows(), 24);
        assert_eq!(term.cols(), 80);
        assert_eq!(term.cursor_pos(), (0, 0));
        assert!(term.cursor_visible());

        term.process_str("Hello");
        assert_eq!(term.cursor_pos(), (0, 5));
    }

    #[test]
    fn test_ansi_colors_and_attributes() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(10, 30);
        term.process_str(
            "\x1b[1mBold\x1b[0m\x1b[3mItalic\x1b[0m\x1b[4mUnderline\x1b[0m\x1b[9mStrike\x1b[0m",
        );
        let grid = term.read_grid(Palette::Default);

        // Bold: "Bold" starting at cell 0
        assert_eq!(grid[0].ch(), 'B');
        assert!(grid[0].attrs().bold());
        assert!(!grid[0].attrs().italic());

        // Italic: "Italic" starting at cell 4
        assert_eq!(grid[4].ch(), 'I');
        assert!(grid[4].attrs().italic());
        assert!(!grid[4].attrs().bold());

        // Underline: "Underline" starting at cell 10
        assert_eq!(grid[10].ch(), 'U');
        assert!(grid[10].attrs().underline());

        // Strikethrough: "Strike" starting at cell 19
        assert_eq!(grid[19].ch(), 'S');
        assert!(grid[19].attrs().strikethrough());

        // 24-bit TrueColor RGB check on row 1
        term.process_str("\r\n\x1b[38;2;12;34;56;48;2;78;90;12mColor\x1b[0m");
        let grid2 = term.read_grid(Palette::Default);
        let cell = &grid2[30]; // row 1, col 0
        assert_eq!(cell.ch(), 'C');
        assert_eq!(cell.fg_rgb, (12 << 16) | (34 << 8) | 56);
        assert_eq!(cell.bg_rgb, (78 << 16) | (90 << 8) | 12);
    }

    #[test]
    fn test_zero_alloc_read_grid_and_palette_switching() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(4, 10);
        term.process_str("\x1b[31mRED\x1b[0m");

        let mut buffer = [PackedCell {
            codepoint: 0,
            fg_rgb: 0,
            bg_rgb: 0,
            attributes: 0,
        }; 40];

        // 1. Read with Default palette (red = 0xCD0000)
        let count = term.read_grid_into(&mut buffer, Palette::Default);
        assert_eq!(count, 40);
        assert_eq!(buffer[0].ch(), 'R');
        assert_eq!(buffer[0].fg_rgb, 0xCD0000);

        // 2. Read with Nord palette (red = 0xBF616A)
        term.read_grid_into(&mut buffer, Palette::Nord);
        assert_eq!(buffer[0].ch(), 'R');
        assert_eq!(buffer[0].fg_rgb, 0xBF616A);

        // 3. Read with Solarized Light palette (red = 0xDC322F)
        term.read_grid_into(&mut buffer, Palette::SolarizedLight);
        assert_eq!(buffer[0].ch(), 'R');
        assert_eq!(buffer[0].fg_rgb, 0xDC322F);
    }

    #[test]
    fn test_resize_and_line_wrap_scrollback() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::with_config(3, 5, 20, Osc52Policy::AlwaysAllow);
        // Write 6 characters into a 5-column grid; should wrap after 5th char
        term.process_str("123456");

        let grid = term.read_grid(Palette::Default);
        assert_eq!(grid[0].ch(), '1');
        assert_eq!(grid[4].ch(), '5');
        assert_eq!(grid[5].ch(), '6');
        assert!(grid[0].attrs().row_wrapped() || grid[4].attrs().row_wrapped());

        let resized = term.resize(5, 10);
        assert!(resized);
        assert_eq!(term.rows(), 5);
        assert_eq!(term.cols(), 10);

        // Push lines beyond viewport to trigger scrollback
        term.process_str("\n\n\n\n\n\n\n\n");
        assert!(term.scrollback_size() > 0);
    }

    #[test]
    fn test_deep_clone_independence() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(5, 10);
        term.process_str("Original");

        let mut cloned = term.clone();
        assert_eq!(term.rows(), cloned.rows());
        assert_eq!(term.cols(), cloned.cols());

        let g1 = term.read_grid(Palette::Default);
        let g2 = cloned.read_grid(Palette::Default);
        assert_eq!(g1[0].ch(), 'O');
        assert_eq!(g2[0].ch(), 'O');

        // Mutating cloned terminal must not affect original
        cloned.process_str("\x1b[1;1HModified");
        let g1_after = term.read_grid(Palette::Default);
        let g2_after = cloned.read_grid(Palette::Default);
        assert_eq!(g1_after[0].ch(), 'O');
        assert_eq!(g2_after[0].ch(), 'M');
    }

    #[test]
    fn test_window_title_and_osc52_clipboard() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::with_config(5, 20, 100, Osc52Policy::AlwaysAllow);
        assert_eq!(term.window_title(), None);
        assert_eq!(term.last_clipboard_write(), None);
        assert_eq!(term.clipboard_write_count(), 0);

        // Set window title via OSC 2
        term.process_str("\x1b]2;Rust Terminal\x07");
        assert_eq!(term.window_title(), Some("Rust Terminal".to_string()));

        // Set clipboard via OSC 52 (Base64 of "Hello Rust" is "SGVsbG8gUnVzdA==")
        term.process_str("\x1b]52;c;SGVsbG8gUnVzdA==\x07");
        assert_eq!(term.clipboard_write_count(), 1);
        assert_eq!(term.last_clipboard_write(), Some("Hello Rust".to_string()));
    }

    #[test]
    fn test_bell_count_clear_reset() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(5, 10);
        assert_eq!(term.bell_count(), 0);

        // Send 3 bell signals
        term.process_str("\x07\x07\x07");
        assert_eq!(term.bell_count(), 3);

        term.process_str("Hello");
        assert_eq!(term.cursor_pos(), (0, 5));

        term.clear();
        let grid = term.read_grid(Palette::Default);
        assert_eq!(grid[0].ch(), ' ');

        term.reset();
        assert_eq!(term.cursor_pos(), (0, 0));
    }

    #[test]
    fn test_text_selection_extraction() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(5, 20);
        term.process_str("Hello World\r\nSecond Line");

        let sel_hello = term.extract_selection(0, 0, 0, 4);
        assert_eq!(sel_hello, "Hello");

        let sel_world = term.extract_selection(0, 6, 0, 10);
        assert_eq!(sel_world, "World");
    }

    #[test]
    fn test_process_bytes_slice() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(4, 15);
        let raw_bytes: [u8; 5] = *b"ABCDE";
        term.process_bytes(&raw_bytes);
        assert_eq!(term.cursor_pos(), (0, 5));
        let grid = term.read_grid(Palette::Default);
        assert_eq!(grid[0].ch(), 'A');
        assert_eq!(grid[4].ch(), 'E');
    }

    #[test]
    fn test_raw_color_from_packed() {
        assert_eq!(RawColor::from_packed(-1), RawColor::Default);
        assert_eq!(RawColor::from_packed(-100), RawColor::Default);

        let tag1 = (1 << 24) | 42;
        assert_eq!(RawColor::from_packed(tag1), RawColor::Indexed(42));

        let tag2 = (2 << 24) | 200;
        assert_eq!(RawColor::from_packed(tag2), RawColor::Indexed(200));

        let rgb = (12 << 16) | (34 << 8) | 56;
        assert_eq!(RawColor::from_packed(rgb), RawColor::Rgb(12, 34, 56));
    }

    #[test]
    fn test_wide_char_attributes_and_glyph() {
        let wide_char_attrs = CellAttributes(CellAttributes::WIDE_CHAR);
        assert!(wide_char_attrs.wide_char());
        assert!(!wide_char_attrs.wide_spacer());

        let wide_spacer_attrs = CellAttributes(CellAttributes::WIDE_SPACER);
        assert!(wide_spacer_attrs.wide_spacer());
        assert!(!wide_spacer_attrs.wide_char());

        let cell_char = PackedCell {
            codepoint: '界' as i32,
            fg_rgb: (1 << 24) | 4,
            bg_rgb: -1,
            attributes: CellAttributes::WIDE_CHAR as i32,
        };
        assert_eq!(cell_char.glyph(), "界");
        assert_eq!(cell_char.fg_raw(), RawColor::Indexed(4));
        assert_eq!(cell_char.bg_raw(), RawColor::Default);

        let cell_spacer = PackedCell {
            codepoint: ' ' as i32,
            fg_rgb: 0,
            bg_rgb: -1,
            attributes: CellAttributes::WIDE_SPACER as i32,
        };
        assert_eq!(cell_spacer.glyph(), "");
    }

    #[test]
    fn test_mouse_tracking_mode() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(10, 40);
        assert_eq!(term.mouse_tracking_mode(), MouseTrackingMode::None);

        term.process_str("\x1b[?1000h");
        assert_eq!(term.mouse_tracking_mode(), MouseTrackingMode::Click);

        term.process_str("\x1b[?1002h");
        assert_eq!(term.mouse_tracking_mode(), MouseTrackingMode::CellMotion);

        term.process_str("\x1b[?1003h");
        assert_eq!(term.mouse_tracking_mode(), MouseTrackingMode::AllMotion);

        term.process_str("\x1b[?1000l");
        assert_eq!(term.mouse_tracking_mode(), MouseTrackingMode::None);
    }

    #[test]
    fn test_sgr_mouse_mode() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(10, 40);
        assert!(!term.sgr_mouse_mode());

        term.process_str("\x1b[?1006h");
        assert!(term.sgr_mouse_mode());

        term.process_str("\x1b[?1006l");
        assert!(!term.sgr_mouse_mode());
    }

    #[test]
    fn test_tgk_modes_1016_2033_2048() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(10, 40);
        assert!(!term.sgr_pixels_mouse_mode());
        assert!(!term.in_band_resize_enabled());
        assert!(!term.visibility_reporting_enabled());
        assert!(term.is_visible());
        assert_eq!(term.report_visibility_changed(false), None);
        assert!(!term.is_visible());

        // DEC mode 1016: SGR-Pixels mouse coordinates
        term.process_str("\x1b[?1016h");
        assert!(term.sgr_pixels_mouse_mode());
        term.process_str("\x1b[?1016l");
        assert!(!term.sgr_pixels_mouse_mode());

        // DEC mode 2048: In-band resize notifications
        term.process_str("\x1b[?2048h");
        assert!(term.in_band_resize_enabled());
        assert_eq!(term.drain_response(), Some("\x1b[48;10;40;160;320t".to_string()));
        term.process_str("\x1b[?2048l");
        assert!(!term.in_band_resize_enabled());

        // DEC mode 2033: Visibility reporting + CSI ? 998 n query
        term.process_str("\x1b[?2033h");
        assert!(term.visibility_reporting_enabled());
        assert_eq!(term.drain_response(), Some("\x1b[?999;2n".to_string()));
        term.process_str("\x1b[?998n");
        assert_eq!(term.drain_response(), Some("\x1b[?999;2n".to_string()));

        assert_eq!(
            term.report_visibility_changed(true),
            Some("\x1b[?999;1n".to_string()),
        );
        assert!(term.is_visible());
        assert_eq!(term.drain_response(), Some("\x1b[?999;1n".to_string()));
        assert_eq!(term.drain_response(), None);

        term.process_str("\x1b[?2033l");
        assert!(!term.visibility_reporting_enabled());
    }

    #[test]
    fn test_read_viewport_into_ansi_raw() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::with_config(3, 10, 50, Osc52Policy::AlwaysAllow);
        term.process_str("Row 0\r\nRow 1\r\nRow 2\r\n\x1b[31mRow 3\x1b[0m\r\nRow 4");

        let mut buffer = [PackedCell {
            codepoint: 0,
            fg_rgb: 0,
            bg_rgb: 0,
            attributes: 0,
        }; 30];

        let count = term.read_viewport_into(&mut buffer, 0, Palette::AnsiRaw);
        assert_eq!(count, 30);

        let vp = term.read_viewport(0, Palette::AnsiRaw);
        assert_eq!(vp.len(), 30);

        if term.scrollback_size() > 0 {
            let scrolled = term.read_viewport(1, Palette::AnsiRaw);
            assert_eq!(scrolled.len(), 30);
        }
    }

    #[test]
    fn test_underline_style_bitmask() {
        let none = CellAttributes(0);
        assert_eq!(none.underline_style(), UnderlineStyle::None);

        let single = CellAttributes(
            (UnderlineStyle::Single as u32) << CellAttributes::UNDERLINE_STYLE_SHIFT,
        );
        assert_eq!(single.underline_style(), UnderlineStyle::Single);

        let double = CellAttributes(
            (UnderlineStyle::Double as u32) << CellAttributes::UNDERLINE_STYLE_SHIFT,
        );
        assert_eq!(double.underline_style(), UnderlineStyle::Double);

        let curly =
            CellAttributes((UnderlineStyle::Curly as u32) << CellAttributes::UNDERLINE_STYLE_SHIFT);
        assert_eq!(curly.underline_style(), UnderlineStyle::Curly);

        let dotted = CellAttributes(
            (UnderlineStyle::Dotted as u32) << CellAttributes::UNDERLINE_STYLE_SHIFT,
        );
        assert_eq!(dotted.underline_style(), UnderlineStyle::Dotted);

        let dashed = CellAttributes(
            (UnderlineStyle::Dashed as u32) << CellAttributes::UNDERLINE_STYLE_SHIFT,
        );
        assert_eq!(dashed.underline_style(), UnderlineStyle::Dashed);
    }

    #[test]
    fn test_cursor_shape_and_control_modes() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(5, 20);
        assert_eq!(term.cursor_shape(), CursorShape::Block);
        assert!(!term.cursor_blinking());
        assert!(!term.synchronized_output());
        assert!(!term.focus_reporting());

        // DECSCUSR 6: steady beam (shape = Beam, blinking = false)
        term.process_str("\x1b[6 q");
        assert_eq!(term.cursor_shape(), CursorShape::Beam);
        assert!(!term.cursor_blinking());

        // DECSCUSR 3: blinking underline (shape = Underline, blinking = true)
        term.process_str("\x1b[3 q");
        assert_eq!(term.cursor_shape(), CursorShape::Underline);
        assert!(term.cursor_blinking());

        // DEC mode 2026: Synchronized output
        term.process_str("\x1b[?2026h");
        assert!(term.synchronized_output());
        term.process_str("\x1b[?2026l");
        assert!(!term.synchronized_output());

        // DEC mode 1004: Focus reporting
        term.process_str("\x1b[?1004h");
        assert!(term.focus_reporting());
        term.process_str("\x1b[?1004l");
        assert!(!term.focus_reporting());
    }

    #[test]
    fn test_kitty_keyboard_and_drain_response() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(5, 20);
        assert_eq!(term.kitty_keyboard_flags(), 0);
        assert_eq!(term.drain_response(), None);

        // Push Kitty progressive keyboard flag: 1 (DISAMBIGUATE_ESCAPE_CODES)
        term.process_str("\x1b[>1u");
        assert_eq!(term.kitty_keyboard_flags(), 1);

        // Query Kitty keyboard flags: \x1b[?u triggers response \x1b[?1u
        term.process_str("\x1b[?u");
        assert_eq!(term.drain_response(), Some("\x1b[?1u".to_string()));
        assert_eq!(term.drain_response(), None);

        // Encode key event for Escape (codepoint 27) with active flag 1
        let encoded = term.encode_key_event(27, 0, 1);
        assert_eq!(encoded, "\x1b[27u");
    }

    #[test]
    fn test_semantic_shell_integration() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(5, 30);
        assert_eq!(term.working_directory(), None);
        assert_eq!(term.last_exit_code(), None);
        assert!(!term.is_command_running());
        assert_eq!(term.extract_last_command_output(), None);

        // OSC 7 working directory
        term.process_str("\x1b]7;file://localhost/tmp/rust-project\x07");
        assert_eq!(
            term.working_directory(),
            Some("/tmp/rust-project".to_string()),
        );

        // OSC 133 semantic command execution
        term.process_str(
            "\x1b]133;A\x07$ \x1b]133;B\x07cargo test\r\n\x1b]133;C\x07test passed\r\n",
        );
        assert!(term.is_command_running());

        term.process_str("\x1b]133;D;0\x07");
        assert!(!term.is_command_running());
        assert_eq!(term.last_exit_code(), Some(0));

        let output = term.extract_last_command_output();
        assert!(output.is_some());
        assert_eq!(output.unwrap().trim(), "test passed");
    }

    #[test]
    fn test_underline_style_from_terminal() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(5, 20);
        term.process_str("\x1b[4:3mCurly\x1b[0m");

        let grid = term.read_grid(Palette::Default);
        assert_eq!(grid[0].ch(), 'C');
        assert!(grid[0].attrs().underline());
        assert_eq!(grid[0].attrs().underline_style(), UnderlineStyle::Curly);
    }

    #[test]
    fn test_packed_cell_default_and_extra_cluster_bit() {
        let cell = PackedCell::default();
        assert_eq!(cell.codepoint, ' ' as i32);
        assert_eq!(cell.fg_rgb, 0);
        assert_eq!(cell.bg_rgb, -1);
        assert_eq!(cell.attributes, 0);
        assert!(!cell.attrs().has_extra_cluster());

        let clustered = CellAttributes(CellAttributes::HAS_EXTRA_CLUSTER);
        assert!(clustered.has_extra_cluster());

        let search_opts = SearchOptions::default();
        assert!(search_opts.ignore_case);
        assert!(!search_opts.use_regex);
        assert!(!search_opts.whole_word);
    }

    #[test]
    fn test_progress_reporting() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(5, 20);
        assert_eq!(term.progress(), None);

        term.process_str("\x1b]9;4;1;42\x07");
        assert_eq!(
            term.progress(),
            Some(TerminalProgress {
                state: ProgressState::Normal,
                progress: Some(42),
            }),
        );

        term.process_str("\x1b]9;4;2;99\x07");
        assert_eq!(
            term.progress(),
            Some(TerminalProgress {
                state: ProgressState::Error,
                progress: Some(99),
            }),
        );

        term.process_str("\x1b]9;4;3\x07");
        assert_eq!(
            term.progress(),
            Some(TerminalProgress {
                state: ProgressState::Indeterminate,
                progress: None,
            }),
        );

        term.process_str("\x1b]9;4;4;15\x07");
        assert_eq!(
            term.progress(),
            Some(TerminalProgress {
                state: ProgressState::Paused,
                progress: Some(15),
            }),
        );

        term.process_str("\x1b]9;4;0\x07");
        assert_eq!(term.progress(), None);
    }

    #[test]
    fn test_theme_reporting() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(5, 20);
        assert!(!term.theme_reporting_enabled());
        assert!(term.is_dark_theme());
        assert_eq!(term.report_theme_changed(false), None);
        assert!(!term.is_dark_theme());

        term.process_str("\x1b[?2031h");
        assert!(term.theme_reporting_enabled());

        term.process_str("\x1b[?996n");
        assert_eq!(term.drain_response(), Some("\x1b[?997;2n".to_string()));

        assert_eq!(
            term.report_theme_changed(true),
            Some("\x1b[?997;1n".to_string()),
        );
        assert!(term.is_dark_theme());
        assert_eq!(term.drain_response(), Some("\x1b[?997;1n".to_string()));
        assert_eq!(term.drain_response(), None);
    }

    #[test]
    fn test_search_and_regex_validation() {
        if !is_native_linked() {
            return;
        }
        assert!(validate_search_regex("foo[0-9]+").is_ok());
        assert!(validate_search_regex("[unclosed").is_err());

        let mut term = Terminal::new(6, 20);
        term.process_str("word a_word Word2\r\n");
        term.process_str("012345678901234567abcdef foo123 foo456");

        assert!(term
            .search(
                "[unclosed",
                SearchOptions {
                    ignore_case: false,
                    use_regex: true,
                    whole_word: false,
                },
            )
            .is_err());

        let whole = term
            .search(
                "WORD",
                SearchOptions {
                    ignore_case: true,
                    use_regex: false,
                    whole_word: true,
                },
            )
            .unwrap();
        assert_eq!(
            whole,
            vec![SearchMatch {
                start_row: 0,
                start_col: 0,
                end_row: 0,
                end_col: 4,
            }],
        );

        let regex_matches = term
            .search(
                r"foo\d+",
                SearchOptions {
                    ignore_case: false,
                    use_regex: true,
                    whole_word: false,
                },
            )
            .unwrap();
        assert_eq!(regex_matches.len(), 2);

        let wrapped_matches = term
            .search(
                "abcdef",
                SearchOptions {
                    ignore_case: false,
                    use_regex: false,
                    whole_word: false,
                },
            )
            .unwrap();
        assert_eq!(
            wrapped_matches,
            vec![SearchMatch {
                start_row: 1,
                start_col: 18,
                end_row: 2,
                end_col: 4,
            }],
        );
    }

    #[test]
    fn test_grapheme_cluster_extraction() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::with_config(2, 10, 10, Osc52Policy::AlwaysAllow);
        assert!(term.grapheme_clustering_enabled());

        let accent = "e\u{0301}";
        let zwj_family = "👨\u{200D}👩\u{200D}👧";
        term.process_str(accent);
        term.process_str(zwj_family);
        term.process_str("🚀");

        let grid = term.read_grid(Palette::Default);
        assert!(grid[0].attrs().has_extra_cluster());
        assert!(grid[1].attrs().has_extra_cluster());
        assert!(grid[2].attrs().wide_spacer());
        assert!(!grid[3].attrs().has_extra_cluster());

        assert_eq!(term.cell_grapheme(0, 0), Some(accent.to_string()));
        assert_eq!(term.cell_grapheme(0, 1), Some(zwj_family.to_string()));
        assert_eq!(term.cell_grapheme(0, 2), Some(String::new()));
        assert_eq!(term.cell_grapheme(-1, 0), None);
        assert_eq!(term.cell_grapheme(0, 10), None);

        term.process_str("\r\nL1\r\nL2");
        assert!(term.scrollback_size() >= 1);
        assert_eq!(
            term.viewport_cell_grapheme(0, 0, 1),
            Some(accent.to_string()),
        );

        term.process_str("\x1b[?2027l");
        assert!(!term.grapheme_clustering_enabled());
        term.process_str("\x1b[?2027h");
        assert!(term.grapheme_clustering_enabled());
    }

    #[test]
    fn test_dynamic_and_effective_palette_rgb() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::new(5, 20);
        assert_eq!(term.dynamic_foreground_rgb(), None);
        assert_eq!(term.dynamic_background_rgb(), None);
        assert_eq!(term.dynamic_cursor_rgb(), None);
        assert_eq!(term.dynamic_palette_rgb(1), None);
        assert_eq!(term.effective_palette_rgb(1, Palette::Default), 0xCD0000);
        assert_eq!(term.effective_palette_rgb(1, Palette::Nord), 0xBF616A);

        term.process_str(
            "\x1b]4;1;rgb:12/34/56\x07\x1b]10;rgb:aa/bb/cc\x07\x1b]11;rgb:11/22/33\x07\x1b]12;rgb:44/55/66\x07",
        );
        assert_eq!(term.dynamic_palette_rgb(1), Some(0x123456));
        assert_eq!(term.effective_palette_rgb(1, Palette::Default), 0x123456);
        assert_eq!(term.dynamic_foreground_rgb(), Some(0xAABBCC));
        assert_eq!(term.dynamic_background_rgb(), Some(0x112233));
        assert_eq!(term.dynamic_cursor_rgb(), Some(0x445566));

        term.process_str("\x1b]104;1\x07\x1b]110\x07\x1b]111\x07\x1b]112\x07");
        assert_eq!(term.dynamic_palette_rgb(1), None);
        assert_eq!(term.effective_palette_rgb(1, Palette::Default), 0xCD0000);
        assert_eq!(term.dynamic_foreground_rgb(), None);
        assert_eq!(term.dynamic_background_rgb(), None);
        assert_eq!(term.dynamic_cursor_rgb(), None);
    }

    #[test]
    fn test_wrapped_line_flags() {
        if !is_native_linked() {
            return;
        }
        let mut term = Terminal::with_config(2, 4, 10, Osc52Policy::AlwaysAllow);
        term.process_str("123456\r\nABCDEF");

        assert_eq!(term.scrollback_size(), 2);
        assert!(term.is_scrollback_row_wrapped(0));
        assert!(!term.is_scrollback_row_wrapped(1));
        assert!(!term.is_scrollback_row_wrapped(-1));

        assert!(term.is_row_wrapped(0));
        assert!(!term.is_row_wrapped(1));
        assert!(!term.is_row_wrapped(-1));

        assert!(term.is_line_wrapped(0));
        assert!(!term.is_line_wrapped(1));
        assert!(term.is_line_wrapped(2));
        assert!(!term.is_line_wrapped(3));
        assert!(!term.is_line_wrapped(-1));
        assert!(!term.is_line_wrapped(99));

        let vp = term.read_viewport(2, Palette::Default);
        assert!(vp[0].attrs().row_wrapped());
        assert!(!vp[4].attrs().row_wrapped());
    }
}
