# SweetEditor core (FinalScave/SweetEditor) — C API research for a read-only editor

Lane A, research only. No lumkit code was read or copied; only the public
`FinalScave/SweetEditor` repo (headers, docs, CMake, Gradle metadata, license
files, and — for ownership semantics the header leaves ambiguous — `src/c_api.cpp`).

- Clone: `~/workspace/sweeteditor-compose-rotalexdev/research-core/SweetEditor`
- Commit examined: `bd4330e70eda5c71b71ecac54cf7312d82d2eae2` (2026-08-11, "feat(diff): add cross-platform diff presentation"), shallow clone of `main` HEAD at research time.
- Nothing was built or run; all statements are from reading sources. Items marked
  *(src-observed)* come from `src/c_api.cpp`, not from a documented guarantee.

## 0. Conclusion

The core is usable as a read-only editor engine behind our own wrapper:

- One authoritative header: `include/sweeteditor/c_api.h` — 156 `EDITOR_API`
  declarations (155 + Windows-only `init_unhandled_exception_handler`).
  `docs/en/api-editor-core.md` says "all 153 functions" and is already stale
  (the 4 diff functions postdate it); the header wins, per the doc itself.
- `extern "C"`, opaque `intptr_t` handles, and almost every state-changing call
  returns a **CoreProtocol binary payload** (`const uint8_t*` + `size_t* out_size`),
  little-endian, no version field, no self-description. Our wrapper must implement
  encoders/decoders for: `EditorOptions`, `EditorActionResult`, `EditorRenderModel`,
  `LayoutMetrics`, `ScrollMetrics`, `GestureEvent`, and the decoration payloads we use.
- Text measurement is injected as a struct of 4 function pointers passed **by value**
  at creation. That is the hard part for JVM: Android needs a JNI shim we write
  ourselves (trampolines into Kotlin), desktop JVM can use FFM (Java 22+) upcalls,
  exactly as upstream Swing does.
- License is clean MIT for the core, but **the published Maven artifact does not
  match this repo** (see §7): do not depend on `com.qiplat:sweeteditor` from Maven
  Central; build the native lib from this source (or vendor `prebuilt/`) ourselves.

## 1. License verification

| Component | File | License | Notes |
|---|---|---|---|
| SweetEditor core + platform layers in repo | `LICENSE` | **MIT**, Copyright (c) 2026 Scave | Standard MIT text, verified verbatim. Also duplicated at `platform/Flutter/sweeteditor/LICENSE`, `platform/OHOS/sweeteditor/LICENSE` (same MIT/Scave). |
| simdutf v7.7.0 | `3dparty/simdutf/LICENSE`, `METADATA` | **Apache-2.0 OR MIT** (dual; pick MIT) | Headers + **prebuilt static libs** per platform/ABI under `3dparty/simdutf/lib/...`. Linked into the shared lib; merged into the static lib (`cmake/MergeStaticLib.cmake`). |
| nlohmann/json v3.12.0 | `3dparty/nlohmann_json/LICENSE` | MIT (Niels Lohmann) | Header-only, linked as interface target. |
| utfcpp (version "unknown" in METADATA) | `3dparty/utfcpp/LICENSE` | **BSL-1.0** (Boost) | Header-only. BSL-1.0 requires the license notice in copies of the software; fine for binary distribution with attribution file. Unpinned version is a (minor) reproducibility smell. |
| Catch2 v3.10.0 | `3dparty/catch2/LICENSE` | BSL-1.0 | Tests only (`SWEETEDITOR_BUILD_TESTS`); not in the shipped lib. |
| Gson (Android/Swing Java layers only) | `platform/Android/gradle/libs.versions.toml` (2.13.2), `platform/Swing/sweeteditor/build.gradle` (2.11.0) | Apache-2.0 (upstream) | Only if we reuse their Java layer — we plan our own wrapper, so avoidable. The C core itself does not depend on Gson. |

Attribution to ship: SweetEditor MIT notice, simdutf MIT (or Apache-2.0) notice,
nlohmann/json MIT notice, utfcpp BSL-1.0 notice.

## 2. C API surface needed for read-only

All signatures below are copied exactly from `include/sweeteditor/c_api.h`
(line-wrapped only). Conventions from the header preamble:

- `editor_handle` / `document_handle` are `intptr_t` from `create_editor` / `create_document_*`.
- Line/column are 0-based; **columns are UTF-16 code-unit offsets**
  (`docs/en/platform-implementation-standard.md`: "columns are measured in UTF-16
  character offsets"; `document.h` confirms UTF-16 column counts). This matches
  Kotlin `String` indexing — good for us.
- Binary payloads: CoreProtocol little-endian. `U8String` = `u32 byte_length` + UTF-8
  bytes; `List<T>` = `u32 count` + items; `bool_u8` = 1 byte, `bool_i32` = i32;
  `PointF` = f32 x, f32 y; `TextPosition` = i32 line, i32 column;
  `TextRange` = start, end. `Size` = f32 width, f32 height *(from protocol types)*.
- Colors are ARGB `int32_t`; background `0` = transparent.

### 2.1 Text measurer callbacks (create-time)

```c
typedef struct {
  float(EDITOR_CALL* measure_text_width)(const U16Char* text, int32_t font_style);
  float(EDITOR_CALL* measure_inlay_hint_width)(const U16Char* text);
  float(EDITOR_CALL* measure_icon_width)(int32_t icon_id);
  void(EDITOR_CALL* get_font_metrics)(float* arr, size_t length);
} text_measurer_t;
```

- `U16Char` is `char16_t` (C++) / `uint16_t` (C) everywhere except Windows C++
  (`wchar_t`). `EDITOR_CALL` is `__stdcall` on Windows, empty elsewhere.
  `EDITOR_API` is visibility-default / `__declspec(dllexport|dllimport)`.
- `text` is **null-terminated UTF-16 with no length** — an embedded U+0000 in the
  document truncates measurement. Acceptable for source code; note it.
- `font_style` bit flags (`decoration.h`): `FONT_STYLE_NORMAL=0`, `BOLD=1`,
  `ITALIC=2`, `STRIKETHROUGH=4`. The measurer must measure with
  the same font/size/scale the renderer will draw with, per style.
- `get_font_metrics(arr, length)`: core passes `length=2`, reads `arr[0]=ascent`,
  `arr[1]=descent` *(src-observed; web doc adds: ascent normally negative,
  descent positive)*.
- Null callbacks are tolerated *(src-observed)*: `measure_text_width=NULL` → width 0
  (layout collapses — don't), `measure_inlay_hint_width=NULL` → falls back to
  `measure_text_width(text, ITALIC)`, `measure_icon_width=NULL` → 0,
  `get_font_metrics=NULL` → {0,0}. For read-only without inlay hints/icons we still
  must supply real `measure_text_width` + `get_font_metrics`.
- Callbacks are invoked synchronously from inside core calls (layout/render-model
  build). They must not call back into the same editor handle (no reentrancy
  guarantee documented), must be cheap/cached, and the trampoline + any captured
  state must stay alive until `free_editor` (doc: "Callback storage and any platform
  trampoline must remain valid until the editor is freed").
- After a font/size/scale change: `editor_on_font_metrics_changed` (below) to
  invalidate measurement caches.

### 2.2 Lifecycle / set text

```c
EDITOR_API intptr_t create_document_from_utf8(const char* text);
EDITOR_API intptr_t create_document_from_utf16(const U16Char* text);
EDITOR_API intptr_t create_document_from_file(const char* path);
EDITOR_API void free_document(intptr_t document_handle);
EDITOR_API char* get_document_utf8(intptr_t document_handle);
EDITOR_API U16Char* get_document_utf16(intptr_t document_handle);
EDITOR_API size_t get_document_line_count(intptr_t document_handle);
EDITOR_API char* get_document_line_utf8(intptr_t document_handle, size_t line);
EDITOR_API U16Char* get_document_line_utf16(intptr_t document_handle, size_t line);

EDITOR_API intptr_t create_editor(text_measurer_t measurer, const uint8_t* options_data, size_t options_size);
EDITOR_API void free_editor(intptr_t editor_handle);
EDITOR_API const uint8_t* editor_set_document(intptr_t editor_handle, intptr_t document_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_set_read_only(intptr_t editor_handle, int read_only, size_t* out_size);
EDITOR_API int editor_is_read_only(intptr_t editor_handle);
```

- There is no `set_text` on the editor: text changes = create a new `Document` and
  `editor_set_document` again (or use editing APIs, which read-only mode blocks).
  `create_document_from_file` uses mmap (`MappedFileBuffer`, src-observed) — nice
  for large files, but path-based; from Kotlin we'd normally pass UTF-8/UTF-16 text.
  Note both text constructors take null-terminated strings (embedded NUL truncates).
- `create_editor` `options_data` = `EditorOptions` payload, fields in order:
  `f32 touch_slop` (10), `i64 double_tap_timeout` (300), `i64 long_press_ms` (500),
  `f32 fling_friction` (3.5), `f32 fling_min_velocity` (50),
  `f32 fling_max_velocity` (8000), `u64 max_undo_stack_size` (512),
  `i64 key_chord_timeout_ms` (2000), `bool_u8 reveal_selection_end_on_select_all`
  (false). Defaults from `editor_types.h`. Passing `NULL,0` keeps defaults
  *(src-observed; undocumented — prefer encoding defaults explicitly)*. A malformed
  payload silently falls back to defaults *(src-observed)*.
- `editor_set_document` shares ownership: the editor holds a `SharedPtr<Document>`
  *(src-observed)*, so `free_document` after a successful set does not invalidate
  the editor's copy — but the handle is then dead for further calls. Simplest safe
  order: keep document handle alive while attached; on replace/free editor first,
  then `free_document`.
- Read-only sequence: create document → create editor (measurer+options) →
  `editor_set_document` → `editor_set_read_only(h, 1, &n)` → viewport/config →
  spans/folds → render loop. Whether read-only still allows selection/scroll/fold
  toggling is not stated in the header; upstream Android README lists read-only as a
  runtime setting alongside selection/scrolling features. **Verify with an
  integration test once we build** (selection + fold toggle under read-only is the
  whole point of our use case).

### 2.3 Viewport / appearance config (all return `EditorActionResult` payload)

```c
EDITOR_API const uint8_t* editor_set_viewport(intptr_t editor_handle, int32_t width, int32_t height, size_t* out_size);
EDITOR_API const uint8_t* editor_on_font_metrics_changed(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_set_fold_arrow_mode(intptr_t editor_handle, int mode, size_t* out_size);   // 0=AUTO 1=ALWAYS 2=HIDDEN
EDITOR_API const uint8_t* editor_set_wrap_mode(intptr_t editor_handle, int mode, size_t* out_size);         // 0=NONE 1=CHAR_BREAK 2=WORD_BREAK
EDITOR_API const uint8_t* editor_set_tab_size(intptr_t editor_handle, int tab_size, size_t* out_size);      // default 4, min 1
EDITOR_API const uint8_t* editor_set_scale(intptr_t editor_handle, float scale, size_t* out_size);
EDITOR_API const uint8_t* editor_set_line_spacing(intptr_t editor_handle, float add, float mult, size_t* out_size);
EDITOR_API const uint8_t* editor_set_content_start_padding(intptr_t editor_handle, float padding, size_t* out_size);
EDITOR_API const uint8_t* editor_set_show_split_line(intptr_t editor_handle, int show, size_t* out_size);
EDITOR_API const uint8_t* editor_set_current_line_render_mode(intptr_t editor_handle, int mode, size_t* out_size); // 0=BACKGROUND 1=BORDER 2=NONE
EDITOR_API const uint8_t* editor_set_render_whitespace(intptr_t editor_handle, int mode, size_t* out_size); // 0=NONE 1=BOUNDARY 2=SELECTION 3=TRAILING 4=ALL
EDITOR_API const uint8_t* editor_set_render_line_breaks(intptr_t editor_handle, int enabled, size_t* out_size);
EDITOR_API const uint8_t* editor_set_gutter_sticky(intptr_t editor_handle, int sticky, size_t* out_size);
EDITOR_API const uint8_t* editor_set_gutter_visible(intptr_t editor_handle, int visible, size_t* out_size);
EDITOR_API const uint8_t* editor_set_handle_config(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_scrollbar_config(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_editor_render_colors(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_editor_range_effect_styles(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_get_layout_metrics(intptr_t editor_handle, size_t* out_size);
```

Payloads:
- `HandleConfig`: `HandleHitArea start, end`; each = `f32 left, top, right, bottom`
  (selection-handle hit areas; geometry drawing is ours).
- `ScrollbarConfig`: `f32 thickness, f32 min_thumb, f32 thumb_hit_padding,
  enum_i32 mode, bool_u8 thumb_draggable, enum_i32 track_tap_mode,
  u16 fade_delay_ms, u16 fade_duration_ms`.
- `EditorRenderColors`: **9 × i32** per header/`editor_types.h`:
  text, link, active_link, codelens, active_codelens, diff_added_line_bg,
  diff_removed_line_bg, diff_added_gutter_bg, diff_removed_gutter_bg.
  ⚠️ `docs/en/api-editor-core.md` documents only the first 5 — stale; use 9.
- `EditorRangeEffectStyles`: styles per `RangeEffectKind` (selection, search,
  diagnostics, bracket match, …); exact layout in `editor_types.h`/`protocol_codec.h`
  — needed if we want selection/diagnostic colors resolved by core (recommended:
  render model then carries final colors).
- `editor_get_layout_metrics` returns `LayoutMetrics` (not ActionResult):
  `f32 font_height, f32 font_ascent, f32 line_spacing_add, f32 line_spacing_mult,
  f32 line_number_margin, f32 line_number_width, f32 content_start_padding,
  u32 max_gutter_icons, f32 inlay_hint_padding, f32 inlay_hint_margin,
  enum_i32 fold_arrow_mode, bool_i32 has_fold_regions, bool_i32 gutter_sticky,
  bool_i32 gutter_visible`.

Units are raw pixels in viewport space; `editor_set_scale` is the zoom factor.
Our Compose layer must decide px vs dp once (feed px viewport + px measurer, draw
in px), or feed dp everywhere consistently.

### 2.4 Syntax spans / decorations

```c
EDITOR_API const uint8_t* editor_register_text_style(intptr_t editor_handle, uint32_t style_id, int32_t color, int32_t background_color, int32_t font_style, size_t* out_size);
EDITOR_API const uint8_t* editor_register_batch_text_styles(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_line_spans(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_batch_line_spans(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_line_spans(intptr_t editor_handle, size_t line, uint8_t layer, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_highlights_layer(intptr_t editor_handle, uint8_t layer, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_highlights(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_all_decorations(intptr_t editor_handle, size_t* out_size);
```

- Layers (`SpanLayer`, `decoration.h`): `0=SYNTAX, 1=SEMANTIC, 2=OVERLAY`
  (header comments on clear functions mention only 0/1; enum has 3).
- `TextStyle` = `i32 color, i32 background_color, i32 font_style` (ARGB; bg 0=transparent).
- `StyleSpan` = `u32 column, u32 length, u32 style_id` — column/length in UTF-16 units.
- `SetLineSpansPayload` = `u32 line, enum_i32 layer, List<StyleSpan> spans`.
- `SetBatchLineSpansPayload` = `enum_i32 layer, u32 entry_count`, then per entry
  `u32 line, List<StyleSpan> spans`. **Use batch** for whole-document highlighting.
- `RegisterBatchTextStylesPayload` = `u32 entry_count`, then per entry
  `u32 style_id, TextStyle style`.
- Setting spans for a line replaces that line+layer's spans (implied by API shape;
  confirm in integration test). Spans are per logical line — a multi-line token
  (block comment/string) must be split per line by our highlighter.

Other decoration families follow the same single/batch pattern (payload =
`u32 line, List<T>` / `u32 entry_count, (u32 line, List<T>)*`) and are optional for
read-only v1, listed here because they're cheap once the codec exists:

```c
EDITOR_API const uint8_t* editor_set_line_inlay_hints(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_batch_line_inlay_hints(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_line_phantom_texts(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_batch_line_phantom_texts(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_line_gutter_icons(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_batch_line_gutter_icons(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_max_gutter_icons(intptr_t editor_handle, uint32_t count, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_gutter_icons(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_set_line_codelens(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_batch_line_codelens(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_codelens(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_set_line_links(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_batch_line_links(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_links(intptr_t editor_handle, size_t* out_size);
EDITOR_API const char* editor_get_link_target_at(intptr_t editor_handle, size_t line, size_t column);
EDITOR_API const uint8_t* editor_set_line_diagnostics(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_batch_line_diagnostics(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_diagnostics(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_set_line_document_highlights(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_batch_line_document_highlights(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_document_highlights(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_set_indent_guides(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_bracket_guides(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_flow_guides(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_set_separator_guides(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_guides(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_inlay_hints(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_phantom_texts(intptr_t editor_handle, size_t* out_size);
```

Item layouts: `InlayHint = enum_i32 type, u32 column, i32 int_value, U8String text`;
`PhantomText = u32 column, U8String text`; `GutterIcon = i32 icon_id`;
`CodeLensItem = i32 column, i32 command_id, U8String text`;
`LinkSpan = u32 column, u32 length, U8String target`;
`Diagnostic = u32 column, u32 length, enum_i32 severity` (no color — resolved via
range-effect styles); `DocumentHighlight = u32 column, u32 length, enum_i32 kind`;
`IndentGuide`/`FlowGuide = TextPosition start, TextPosition end`;
`BracketGuide = TextPosition parent, TextPosition end, List<TextPosition> children`;
`SeparatorGuide = i32 line, enum_i32 style, i32 count, u32 text_end_column`.

Bracket matching (useful read-only):
```c
EDITOR_API const uint8_t* editor_set_bracket_pairs(intptr_t editor_handle, const uint32_t* open_chars, const uint32_t* close_chars, size_t count, size_t* out_size);
EDITOR_API const uint8_t* editor_set_matched_brackets(intptr_t editor_handle, size_t open_line, size_t open_col, size_t close_line, size_t close_col, size_t* out_size);
EDITOR_API const uint8_t* editor_clear_matched_brackets(intptr_t editor_handle, size_t* out_size);
```
(`editor_set_auto_closing_pairs` exists too — editing-only, skip.)

### 2.5 Folding

```c
EDITOR_API const uint8_t* editor_set_fold_regions(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_toggle_fold(intptr_t editor_handle, size_t line, size_t* out_size);
EDITOR_API const uint8_t* editor_fold_at(intptr_t editor_handle, size_t line, size_t* out_size);
EDITOR_API const uint8_t* editor_unfold_at(intptr_t editor_handle, size_t line, size_t* out_size);
EDITOR_API const uint8_t* editor_fold_all(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_unfold_all(intptr_t editor_handle, size_t* out_size);
EDITOR_API int editor_is_line_visible(intptr_t editor_handle, size_t line);
EDITOR_API void editor_get_visible_line_range(intptr_t editor_handle, int32_t* out_start_line, int32_t* out_end_line);
```

`SetFoldRegionsPayload = List<FoldRegion>`, `FoldRegion = u32 start_line,
u32 end_line, bool_u8 collapsed`. Regions are supplied by us (core does not compute
them from indentation). Fold state surfaces in the render model
(`VisualLine.fold_state`, `fold_markers`, `FOLD_PLACEHOLDER` runs). Tap on the fold
marker presumably toggles via gesture handling — confirm; otherwise hit-test
`fold_markers` rects ourselves and call `editor_toggle_fold`.

### 2.6 Render model (the frame contract)

```c
EDITOR_API const uint8_t* editor_build_render_model(intptr_t editor_handle, size_t* out_size);
```

Wire layout (header, verbatim order):
```
f32 split_x
bool_i32 split_line_visible
f32 scroll_x
f32 scroll_y
Size viewport_size
PointF current_line
enum_i32 current_line_render_mode
List<VisualLine> lines
Cursor cursor
List<RangeEffectRenderItem> range_effects
SelectionHandle selection_start_handle
SelectionHandle selection_end_handle
List<GuideSegment> guide_segments
u32 max_gutter_icons
List<GutterIconRenderItem> gutter_icons
List<FoldMarkerRenderItem> fold_markers
ScrollbarModel vertical_scrollbar
ScrollbarModel horizontal_scrollbar
bool_i32 gutter_sticky
bool_i32 gutter_visible
enum_i32 pointer_cursor_type
```
Nested:
- `VisualLine = i32 logical_line, i32 wrap_index, PointF line_number_position,
  List<VisualRun> runs, enum_i32 kind, bool_i32 owns_gutter_semantics,
  enum_i32 fold_state, i32 line_number, i32 line_background_color,
  i32 gutter_background_color`
  (`kind`: 0=CONTENT 1=PHANTOM 2=CODELENS 3=REMOVED; `fold_state`: 0=NONE
  1=EXPANDED 2=COLLAPSED; `line_number` is 1-based display or -1).
- `VisualRun = enum_i32 type, f32 x, f32 y, U8String text, TextStyle style,
  i32 icon_id, i32 color_value, f32 width, f32 padding, f32 margin, bool_i32 active`
  (`type` VisualRunType: 0=TEXT 1=WHITESPACE 2=TAB 3=NEWLINE 4=INLAY_HINT
  5=PHANTOM_TEXT 6=FOLD_PLACEHOLDER 7=CODELENS 8=LINK).
- `TextStyle = i32 color, i32 background_color, i32 font_style`.
- `Cursor = TextPosition text_position, PointF position, f32 height,
  bool_i32 visible, bool_i32 show_dragger`.
- `Rect = PointF origin, f32 width, f32 height`;
  `SelectionHandle = PointF position, f32 height, bool_i32 visible`.
- `RangeEffectRenderItem = Rect rect, enum_i32 kind, RangeEffectStyle style`;
  kind: 0=SELECTION 1=SEARCH_MATCH 2=SEARCH_CURRENT 3/4/5=DOCUMENT_HIGHLIGHT
  TEXT/READ/WRITE 6/7=LINKED_EDITING_ACTIVE/INACTIVE 8=IME_COMPOSITION
  9=BRACKET_MATCH 10..13=DIAGNOSTIC_ERROR/WARNING/INFO/HINT.
  `RangeEffectStyle = i32 foreground, i32 background, i32 border,
  i32 underline_color, enum_i32 underline_style` (0=NONE 1=SOLID 2=DASHED 3=WAVY).
- `GuideSegment = enum_i32 direction, enum_i32 type, enum_i32 style,
  PointF start, PointF end, bool_i32 arrow_end`.
- `GutterIconRenderItem = i32 logical_line, i32 icon_id, Rect rect`;
  `FoldMarkerRenderItem = i32 logical_line, enum_i32 fold_state, Rect rect`.
- `ScrollbarModel = bool_i32 visible, f32 alpha, bool_i32 thumb_active,
  Rect track, Rect thumb`.
- `pointer_cursor_type`: 0=DEFAULT 1=TEXT 2=HAND.

Implications: core does layout + viewport clipping (only visible lines emitted),
resolves span layers into final per-run `TextStyle`, and gives absolute x/y per run.
Our renderer is a dumb painter: background/gutter, range effects, guides, runs
(text at x,y with style; width provided for bg/underline), line numbers at
`line_number_position`, fold markers, cursor, handles, scrollbars. Coordinates are
viewport space already including scroll (model carries `scroll_x/y` separately for
our own use). Per-frame cost = one FFI call + decode of visible lines only.

### 2.7 Selection / cursor / scroll / gestures / keys

```c
EDITOR_API const uint8_t* editor_set_cursor_position(intptr_t editor_handle, size_t line, size_t column, size_t* out_size);
EDITOR_API void editor_get_cursor_position(intptr_t editor_handle, size_t* out_line, size_t* out_column);
EDITOR_API const uint8_t* editor_select_all(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_set_selection(intptr_t editor_handle, size_t start_line, size_t start_column, size_t end_line, size_t end_column, size_t* out_size);
EDITOR_API int editor_get_selection(intptr_t editor_handle, size_t* out_start_line, size_t* out_start_column, size_t* out_end_line, size_t* out_end_column); // 1=has selection
EDITOR_API const char* editor_get_selected_text(intptr_t editor_handle);
EDITOR_API void editor_get_word_range_at_cursor(intptr_t editor_handle, size_t* out_start_line, size_t* out_start_column, size_t* out_end_line, size_t* out_end_column);
EDITOR_API const char* editor_get_word_at_cursor(intptr_t editor_handle);
EDITOR_API const uint8_t* editor_move_cursor_left(intptr_t editor_handle, int extend_selection, size_t* out_size);
EDITOR_API const uint8_t* editor_move_cursor_right(intptr_t editor_handle, int extend_selection, size_t* out_size);
EDITOR_API const uint8_t* editor_move_cursor_up(intptr_t editor_handle, int extend_selection, size_t* out_size);
EDITOR_API const uint8_t* editor_move_cursor_down(intptr_t editor_handle, int extend_selection, size_t* out_size);
EDITOR_API const uint8_t* editor_move_cursor_to_line_start(intptr_t editor_handle, int extend_selection, size_t* out_size);
EDITOR_API const uint8_t* editor_move_cursor_to_line_end(intptr_t editor_handle, int extend_selection, size_t* out_size);

EDITOR_API const uint8_t* editor_scroll_to_line(intptr_t editor_handle, size_t line, uint8_t behavior, size_t* out_size); // 0=GOTO_TOP 1=GOTO_CENTER 2=GOTO_BOTTOM
EDITOR_API const uint8_t* editor_goto_position(intptr_t editor_handle, size_t line, size_t column, size_t* out_size);
EDITOR_API const uint8_t* editor_ensure_cursor_visible(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_set_scroll(intptr_t editor_handle, float scroll_x, float scroll_y, size_t* out_size);
EDITOR_API const uint8_t* editor_get_scroll_metrics(intptr_t editor_handle, size_t* out_size);
EDITOR_API void editor_get_position_rect(intptr_t editor_handle, size_t line, size_t column, float* out_x, float* out_y, float* out_height);
EDITOR_API void editor_get_cursor_rect(intptr_t editor_handle, float* out_x, float* out_y, float* out_height);

EDITOR_API const uint8_t* editor_handle_gesture_event(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
EDITOR_API const uint8_t* editor_update_pointer_modifiers(intptr_t editor_handle, uint8_t modifiers, size_t* out_size);
EDITOR_API const uint8_t* editor_tick_animations(intptr_t editor_handle, size_t* out_size);
EDITOR_API const uint8_t* editor_handle_key_event(intptr_t editor_handle, uint16_t key_code, const char* text, uint8_t modifiers, size_t* out_size);
EDITOR_API const uint8_t* editor_set_keymap(intptr_t editor_handle, const uint8_t* data, size_t size, size_t* out_size);
```

- `ScrollMetrics = f32 scale, f32 scroll_x, f32 scroll_y, f32 max_scroll_x,
  f32 max_scroll_y, Size content_size, Size viewport_size, f32 text_area_x,
  f32 text_area_width, bool_i32 can_scroll_x, bool_i32 can_scroll_y`.
- `GestureEvent` payload = `enum_i32 type, List<PointF> points, i32 modifiers,
  f32 wheel_delta_x, f32 wheel_delta_y, f32 direct_scale`.
  EventType (`gesture.h`): 0=UNDEFINED, touch 1=TOUCH_DOWN 2=TOUCH_POINTER_DOWN
  3=TOUCH_MOVE 4=TOUCH_POINTER_UP 5=TOUCH_UP 6=TOUCH_CANCEL, mouse 7=MOUSE_DOWN
  8=MOUSE_MOVE 9=MOUSE_UP 10=MOUSE_WHEEL 11=MOUSE_RIGHT_DOWN,
  12=DIRECT_SCALE 13=DIRECT_SCROLL 14=DIRECT_GESTURE_BEGIN 15=DIRECT_GESTURE_END.
  Modifiers bitmask SHIFT=1 CTRL=2 ALT=4 META=8. Wheel: positive up/right.
  This single entry point gives us tap/double-tap/long-press/drag-select/pinch/
  fling/scrollbar-drag handling in core — feed it raw pointer events from Compose.
- `editor_handle_key_event`: optional default keymap (arrows, select-all, copy
  semantics are platform-side); `text=NULL` for special keys. KeyCode enum values
  are in `keymap.h` (not extracted here; only needed if we forward desktop keys).
  For read-only, forwarding navigation/selection keys is enough; do not forward
  text input.
- Search is available read-only-friendly (highlight + navigate) and cheap to add:
  `editor_search`, `editor_find_next_search_match`,
  `editor_find_previous_search_match`, `editor_clear_search`,
  `editor_get_search_state` (signatures in header; `SearchRequest = U8String
  pattern, SearchOptions`; options wire = 4 × bool_i32 + u32 max_matches per doc —
  header comment says just "bool", doc says bool_i32, `search.h` has no wire
  annotation so default bool encoding applies; **verify against `protocol_codec.h`
  before implementing search**). Skip `editor_replace_*` in read-only.

### 2.8 EditorActionResult — return of (almost) every mutating call

```
bool_i32 handled, bool_i32 needs_redraw, enum_i32 source, enum_i32 text_change_kind,
bool_i32 cursor_changed, bool_i32 selection_changed, bool_i32 scroll_changed,
bool_i32 scale_changed, bool_i32 pointer_cursor_changed, bool_i32 composition_changed,
bool_i32 decoration_changed, u32 animation_flags, u32 next_animation_delay_ms,
u32 interaction_flags, List<TextChange> text_changes,
TextPosition cursor_before, TextPosition cursor_after,
bool_i32 has_selection_before, bool_i32 has_selection_after,
TextRange selection_before, TextRange selection_after,
f32 scroll_x_before, f32 scroll_y_before, f32 scroll_x_after, f32 scroll_y_after,
f32 scale_before, f32 scale_after,
enum_i32 pointer_cursor_before, enum_i32 pointer_cursor_after,
enum_i32 ime_host_action, ImeState ime_state,
enum_i32 gesture_type, enum_i32 gesture_event_type, PointF tap_point,
HitTarget hit_target, enum_i32 modifiers, enum_i32 command
```
`TextChange = TextRange range, U8String new_text`;
`HitTarget = enum_i32 type, i32 line, i32 column, i32 icon_id, i32 color_value`
(type: 0=NONE 1=INLAY_HINT_TEXT 2=INLAY_HINT_ICON 3=INLAY_HINT_COLOR, more in
`gesture.h`); `ImeState = enum_i32 result_code, u64 session_id, u64 state_revision,
ImeSelection selection, ImeOffsetRange composition_range` (must decode/skip even in
read-only). `animation_flags`: 1=EDGE_SCROLL 2=FLING 4=TRANSIENT_SCROLLBAR;
nonzero ⇒ schedule `editor_tick_animations` after `next_animation_delay_ms`
(0 = next frame); zero ⇒ stop. `interaction_flags`: 1=PRIMARY_POINTER
2=SELECTION_DRAG 4=VIEWPORT_GESTURE. `gesture_type`: 0=UNDEFINED 1=TAP
2=DOUBLE_TAP 3=LONG_PRESS 4=SCALE 5=SCROLL 6=FAST_SCROLL 7=DRAG_SELECT
8=CONTEXT_MENU — this is how we learn about taps/long-presses for our own menus.
`needs_redraw` drives repaint scheduling. In read-only, `text_changes` should stay
empty; assert/log if not.

Not needed for read-only (exist in header): all editing ops
(`editor_insert_text`, `editor_replace_text`, `editor_delete_text`,
`editor_apply_text_edits`, backspace/delete/line ops, undo/redo + can_undo/can_redo),
auto-indent/insert-spaces setters, snippets/linked editing, IME session APIs,
diff APIs (`editor_set_diff_changes`, `editor_compute_diff`,
`editor_set_batch_diff_line_spans`, `editor_clear_diff`).

## 3. Memory ownership

```c
EDITOR_API void free_u16_string(intptr_t string_ptr);
EDITOR_API void free_u8_string(intptr_t string_ptr);
EDITOR_API void free_binary_data(intptr_t data_ptr);
```

- Every `const uint8_t* + out_size` return is a heap buffer owned by the caller:
  copy/decode exactly `out_size` bytes, then `free_binary_data((intptr_t)ptr)` once.
  `NULL` = failure/no payload (`out_size` set to 0, src-observed).
  ⚠️ Header comments say "excluding extra '\0' terminator", but the implementation
  allocates exactly `size` bytes with **no terminator** (src-observed
  `allocBinaryPayload`). Never read `ptr[out_size]`.
- `get_document_utf8`, `get_document_line_utf8`, `editor_get_selected_text`,
  `editor_get_word_at_cursor`, `editor_get_link_target_at` → owned UTF-8,
  free with `free_u8_string`. `get_document_utf16`, `get_document_line_utf16` →
  owned UTF-16, free with `free_u16_string`. (Header only documents ownership on
  some of these; the doc page confirms all of them.)
  ⚠️ Trap (src-observed): `editor_get_selected_text` / `editor_get_word_at_cursor`
  return the string literal `""` for an invalid handle — freeing that is UB.
  Only call with a valid handle, and treat the result as always-owned.
- Input payloads (`data,size`) and input strings are borrowed for the call duration
  only; core copies what it keeps. Measurer function pointers are retained
  (see §2.1).
- Handles: `free_editor` / `free_document` exactly once; no refcount API exposed.
  Document is shared with the editor after `editor_set_document` (see §2.2).
- Threading: no thread-safety statement anywhere in header/docs. Assume
  single-thread confinement per editor handle (UI thread), measurer callbacks on
  that same thread.

## 4. Build system (CMake)

Root `CMakeLists.txt`: CMake ≥3.10, C++17. Options:

| Option | Default | Meaning |
|---|---|---|
| `SWEETEDITOR_BUILD_SHARED` | ON | target `sweeteditor` → `libsweeteditor.so` / `.dylib` / `sweeteditor.dll` |
| `SWEETEDITOR_BUILD_STATIC` | ON | target `sweeteditor_static` (alias `SweetEditor::sweeteditor_static`), simdutf merged in; defines `SWEETEDITOR_STATIC` publicly |
| `SWEETEDITOR_BUILD_TESTS` | ON if top-level, else OFF | Catch2 tests |
| `SWEETEDITOR_BUILD_ANDROID_JNI` | ON | on Android, compiles `platform/Android/sweeteditor/src/main/cpp/*` (their JNI bridge) into the core objects |
| `SWEETEDITOR_BUILD_WASM_C_ABI` / `_EMBIND` | ON if top-level | Emscripten modules |
| `SWEETEDITOR_BUILD_APPLE_FRAMEWORK` | OFF | Apple only |
| `SWEETEDITOR_SEARCH_IMPL` | `std` | `oniguruma` reserved, **not implemented** (fatal error) |

Target graph (`cmake/SweetEditorTargets.cmake`): `sweeteditor_core_objects` (OBJECT,
all of `src/` except `c_api.cpp`, PIC) + `sweeteditor_c_api_objects` (OBJECT,
`src/c_api.cpp`) → shared and/or static lib. Alias `SweetEditor::sweeteditor`.
Install rules install libs + `include/sweeteditor/*.h`. Platform hooks in
`cmake/platform/{Android,Apple,Emscripten,Linux,OHOS,Windows}.cmake`.
Third-party targets: `SweetEditor3p::{Catch2,NlohmannJson,UtfCpp,Simdutf}`;
simdutf is an imported **prebuilt static** lib selected by platform/ABI — if the
file for your ABI doesn't exist, configure fails fatally. Available simdutf ABIs:
android arm64-v8a/x86_64, linux x86_64/aarch64, macos arm64/x86_64, ios
arm64/simulator-arm64, windows x64 (MSVC .lib / MinGW .a), ohos, emscripten.
**No armeabi-v7a, no x86 Android, no linux armv7** — hard ABI ceiling unless we
build simdutf from source ourselves.

### Android
- Their Gradle library (`platform/Android/sweeteditor/build.gradle`): namespace
  `com.qiplat.sweeteditor`, compileSdk 34, **minSdk 21**, NDK `28.2.13676358`,
  `abiFilters "arm64-v8a", "x86_64"`, CMake args `-DANDROID_STL=c++_static
  -DANDROID=ON -DSWEETEDITOR_BUILD_SHARED=ON -DSWEETEDITOR_BUILD_STATIC=OFF
  -DSWEETEDITOR_BUILD_TESTS=OFF`, release `-Os -DNDEBUG -s`. JNI bridge included
  (default `SWEETEDITOR_BUILD_ANDROID_JNI=ON`); links `android` + `log`.
- For **our own** wrapper: same CMake invocation but
  `-DSWEETEDITOR_BUILD_ANDROID_JNI=OFF` (as `scripts/build-release.sh` does for the
  no-JNI FFI libs) plus our own JNI shim target linking `sweeteditor` (shared) or
  `sweeteditor_static`. `c++_static` avoids shipping `libc++_shared.so`.
- Release script Android: Ninja, `ANDROID_PLATFORM=android-21`, strip with
  `llvm-strip --strip-unneeded`, output `prebuilt/android/<abi>/libsweeteditor.so`.

### Desktop JVM
- No JNI target for desktop in CMake. Upstream Swing calls the C API via **Java 22
  FFM** (`--enable-native-access=ALL-UNNAMED`, preview features in their build),
  loading `prebuilt/` natives bundled as JAR resources
  (`native/{windows-x86_64,linux-x86_64,linux-aarch64,macos-x86_64,macos-aarch64}`),
  resolution order: `-Dsweeteditor.lib.path` → extract JAR resource to
  `~/.sweeteditor/native` → `System.loadLibrary`.
- Building desktop natives ourselves: plain CMake per OS
  (`scripts/build-release.sh`: Linux Ninja `-fPIC`, aarch64 via
  `cmake/linux-aarch64-toolchain.cmake` cross gcc; Windows VS2022 x64;
  macOS Xcode arm64+x86_64, deployment target 11.0; iOS 14.0).
- FFM implication: `text_measurer_t` by value = struct of 4 function pointers —
  FFM needs a `StructLayout` + upcall stubs; doable, and Swing proves the path.
  Alternative for older JVMs: our own JNI shim (same code as Android, minus
  Android specifics). Decision belongs to the wrapper lane; note Compose Desktop
  typically runs JDK 17/21, **not 22** — FFM would force a JDK bump for consumers,
  JNI would not.

## 5. Prebuilt artifacts in repo (`prebuilt/`)

Checked in, stripped release shared libs (sizes at this commit):

| Path | Size |
|---|---|
| `android/arm64-v8a/libsweeteditor.so` | 2.3 MB |
| `android/x86_64/libsweeteditor.so` | 2.7 MB |
| `linux/x86_64/libsweeteditor.so` | 2.5 MB |
| `linux/aarch64/libsweeteditor.so` | 1.9 MB |
| `macos/arm64/libsweeteditor.dylib` (+ xcframework zip) | 1.5 MB |
| `macos/x86_64/libsweeteditor.dylib` | 2.0 MB |
| `ios/arm64`, `ios/simulator-arm64` dylibs (+ xcframework zip) | 1.5 MB ea. |
| `windows/x64/sweeteditor.dll` | 1.3 MB |
| `ohos/arm64-v8a`, `ohos/x86_64` | 2.2 / 2.6 MB |
| `wasm/sweeteditor_c_abi.{js,wasm}`, `sweeteditor_embind.{js,wasm}` | 935 KB wasm |

These are the **no-JNI** C-ABI libs (Android one built with
`SWEETEDITOR_BUILD_ANDROID_JNI=OFF`). Usable directly for FFM/JNI-shim linking,
but they're binaries in git with no checksums/signatures in-repo; building from
source in CI is cleaner and lets us pin the commit.

## 6. Maven `com.qiplat` — ⚠️ does not match this repo

Verified against Maven Central (`repo1.maven.org/maven2/com/qiplat/`) at research time:

- `com.qiplat:sweeteditor` exists, versions `0.0.1, 0.0.2, 1.0.3–1.0.6`,
  latest **1.0.6** (2026-04-06), packaging **aar**. Its POM declares
  **LGPL-2.1-or-later** and SCM `github.com/FinalScave/OpenSweetEditor` — i.e. an
  older, differently-licensed predecessor. Deps: gson 2.13.2, androidx.annotation
  1.1.0, androidx.recyclerview 1.1.0.
- This repo's Gradle files declare `group=com.qiplat`, `version=1.0.0-rc1`
  (Android artifact `sweeteditor`, Swing `sweeteditor-swing`, POM license MIT) —
  but **`1.0.0-rc1` is not on Maven Central and `sweeteditor-swing` returns 404**.
  The READMEs' install snippets (`implementation("com.qiplat:sweeteditor:1.0.0-rc1")`)
  currently don't resolve.
- Conclusion: **do not consume the Maven artifact** (wrong license lineage, old API).
  Vendor/build from this MIT source at a pinned commit. If upstream later publishes
  the MIT line, re-evaluate.

## 7. Risks / open items for the wrapper lane

1. **Protocol stability**: CoreProtocol has no version/magic; field order/width
   changes break decoders silently. Pin the commit; write golden-byte tests for
   every payload we encode/decode; treat upstream upgrades as protocol migrations.
   Docs already drift from header (153 vs 156 functions; EditorRenderColors 5 vs 9
   fields; SearchOptions bool width ambiguous) — generate/verify codecs against
   `protocol_codec.h` + headers, not prose.
2. **Read-only semantics unverified**: selection, fold toggle, gesture scroll,
   search under `editor_set_read_only(1)` need an integration test on a real build.
3. **Measurer fidelity**: layout quality = our measurer. Must match Compose text
   drawing exactly (same font, size, weight/style, letter-spacing 0), handle
   fallback fonts/emoji widths, and cache aggressively (called per run/segment).
   Embedded NUL truncates measurement; tabs are core-computed (`TAB` runs).
4. **ABI ceiling**: arm64-v8a + x86_64 only on Android (simdutf prebuilt), minSdk 21.
   32-bit devices unsupported unless we build simdutf ourselves.
5. **Ownership traps**: no terminator on binary payloads; literal `""` from
   selected-text/word on invalid handle; free functions take `intptr_t`, not pointers.
6. **No threading guarantee**: confine each editor to one thread; measurer upcalls
   (JNI/FFM) happen on that thread — on Android that means our JNI trampoline must
   attach/find the right classloader and not deadlock with Compose layout.
7. **Size**: ~2.3 MB stripped .so per Android ABI (before AAB compression).
8. utfcpp version unpinned in `METADATA`; simdutf is a binary blob in-repo —
   supply-chain note if we build from source: we still link their prebuilt simdutf
   unless we rebuild it from upstream v7.7.0 source.

## 8. Minimal read-only call sequence (for the implementer)

1. `create_document_from_utf8(text)` → doc handle.
2. `create_editor(measurer, options_payload, size)` → editor handle.
3. `editor_set_document`, `editor_set_read_only(1)`, `editor_set_viewport(w,h)`,
   config setters (wrap/tab/gutter/colors/range-effect styles/scrollbar/handle).
4. `editor_register_batch_text_styles`, `editor_set_batch_line_spans(SYNTAX)`,
   optionally SEMANTIC/OVERLAY, `editor_set_fold_regions`, guides/diagnostics as needed.
   (Order vs. set_document: decorations are per-line on the editor; re-apply after
   replacing the document — confirm clearing behavior in integration test.)
5. Frame: `editor_build_render_model` → decode → paint → `free_binary_data`.
6. Input: forward pointers as `GestureEvent` payloads to
   `editor_handle_gesture_event`; decode `EditorActionResult`; if
   `animation_flags != 0`, schedule `editor_tick_animations` per
   `next_animation_delay_ms`; repaint if `needs_redraw`. Keys (desktop):
   `editor_handle_key_event` for navigation/selection only, or the atomic
   `editor_move_cursor_*` / `editor_select_all` calls.
7. Copy: `editor_get_selected_text` → clipboard → `free_u8_string`.
8. Teardown: `free_editor`, then `free_document`; release measurer trampolines last.
