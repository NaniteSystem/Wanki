# Wanki

Anki-like Android app with handwriting answers, notebooks, diary, boards and notes.
Plan and decisions: `docs/PLAN.md` (Russian). The user writes in Russian.

## Modules
- `core/scoring` (JVM) — handwriting scoring against KanjiVG: normalization, Hungarian stroke
  matching, style grouping (connected/broken strokes), metrics, look-alike check, beauty score.
- `core/ink` (JVM) — stroke model, `InkCodec` binary format (v3), `SpatialGrid`, `LiveCache` (per-stroke cache that keeps only live strokes), `InkAffine`, `StrokeEraser`, `StrokeSmoothing`, `PaintOrder`, `StraightLine` (the hold), `Shapes`/`Shape` (clean shapes of held strokes), `LineKeys`,
  `LineSegmenter`, pen `Gestures` (scratch-out), `InsertSpace`, `ZoomFrame`.
- `core/srs` (JVM) — FSRS-6 port of py-fsrs, verified against reference data in tests.
- `core/texts` (JVM) — texts learned by heart: `PieceSplitter` (verse lines / prose sentences), `Words`,
  `VanishingCues`, `FirstLetters`, `Chain`, `TextRating` (recital → FSRS rating), `Portions`, `FsrsTextPlan`,
  `HifzPlan` (sabaq/sabqi/manzil), `ScheduleSwitch`, `WeakPieces`, `TextLoad`; typing practice: `TypingText`
  (folding for comparison), `TypingMatcher` (incremental alignment of typed text to word units, rows banded to ±512
  reading chars), `PieceWords` (stored per-piece word lists, ja readings; number + counter tokens merged into one word),
  `ReadingMarkup` (`{表記|よみ}`), `JapaneseNumbers`, `JapaneseReadings` (frequent words with two readings), `WordHistory`, `TypingScore`;
  `Copybook` (characters of a text/piece for «Прописи» and the run's tally).
- `app` (Android, Compose, Room, androidx.ink, ML Kit Digital Ink / Language ID / Translate).
  Packages: `input` (canvas + touch handling), `data` (Room, `DeckTree` limits, `CardQuery` search,
  `Backup`), `recognition` (ML Kit, TTS `Speaker`), `review`, `practice` (weak-character queue and
  handwriting practice), `reminders`, `importer` (Anki .apkg, CSV/TSV), `ui/*` screens (`browser` =
  card browser + editor), `writing` (writing lab, review drawing), `texts` (`TextWords`: ICU word
  breaking for ja/zh), `ui/texts` (texts list, editor, detail, study screen with cue modes, `VoiceBar`
  recording, `TypingSession`/`TypingBody` = «Печать» mode); `data/TextRepository` owns texts, pieces and the
  recitation log (DB v8); `KuromojiMorphology` is the Japanese analyser (release APK +13.4 MB).

## Build & test
```
./gradlew test                                   # JVM modules
./gradlew :app:assembleDebug :app:testDebugUnitTest   # needs Android SDK (ANDROID_HOME or local.properties)
./gradlew :app:connectedDebugAndroidTest         # migrations, repositories, smoke test (SmokeTest.kt) on an emulator
```
Without an SDK, settings.gradle.kts includes only the JVM modules. Toolchain: Gradle 9.4.1,
Kotlin 2.3.20, AGP 9.1 (built-in Kotlin), KSP 2.3.6. Plugins are on the root buildscript
classpath (see build.gradle.kts) so AGP and KGP share a classloader.

## Conventions
- UI state changes after suspend work must resume on main: use `ui { }` / `rememberUiScope()`
  (ui/common/Ui.kt). Fire-and-forget saves go to `graph.appScope`.
- Stroke points are captured from MotionEvents in `InkInputHandler`; androidx.ink only renders
  the stroke in progress. Stylus vs finger is automatic (`StylusTracker`); on pages
  a finger writes only if the user allowed it (`Settings.fingerWrites`).
- Scoring rules agreed with the user: <60% = Again; missing/extra stroke = wrong unless it is
  handwriting style or the recognizer's first candidate is the target; handwriting quality never
  affects FSRS ratings.
- Room schema changes need a migration (`WankiDatabase`), never destructive fallback. Schemas are
  exported to `app/schemas` (commit them); `MigrationTest` checks each migration on a real SQLite.
- Daily limits follow Anki: a deck's limit caps its whole subtree, learning cards are unlimited; the
  card state before a review is logged (`cardState`) to count today's new/review cards.
- Handwriting results are stored per character (`char_scores`); a character is "weak" when the
  average beauty of its last 5 attempts is below 75. Practice never touches FSRS. «Прописи» of a text or piece
  (`Route.Practice(textId, pieceId)`) run the same practice screen over its characters (unique, reading order, only
  those with a stroke reference — Japanese for now); they feed `char_scores` like any practice, never the text's schedule.
- Text practice (free recital, `StudyKind.PRACTICE`) never touches schedules: it is only logged.
- A used hint (an opened cue word) means a recital is not clean: it cannot pass a cue level or count as
  a clean recall.
- Text content is stored and shown exactly as saved; normalization (case, marks, letter variants) only
  inside comparisons.
- Each piece stores its word list (`text_pieces.words`, `PieceWords`); it is recomputed when the content,
  language or readings change. Per-word typing stats (`text_word_stats`) reset when the word's piece is edited
  (`WordHistory`). `{表記|よみ}` markup is accepted in any text. Typed runs are logged with recitation mode `TYPED`; unfinished attempts live in `typing_drafts`.
- The look is one of four styles (`ui/theme/AppStyle`, chosen in settings apart from light/dark): take colours, gaps, outlines,
  shadows and the desk/paper from `AppTheme.tokens` / `MaterialTheme`, never `Color(0x…)` in a screen; cards, bars, menus and
  dialogs are `AppCard`, `AppBar`, `AppMenu`, `AppDialog` (`ui/common/AppSurfaces.kt`). `AppStyleTest` checks contrast.
- Writing canvases stay paper-colored (`WritingPaper`) in the dark theme; page paper is light in both modes.
- Navigation state is saveable (`RouteCodec`); MainActivity handles configuration changes itself.
- Ink saves after every finished gesture through `SerialSaver`; errors are shown, never swallowed.
- Ink format is `InkCodec` v3: one length-prefixed, self-contained chunk per stroke (`encodeStroke`/`assemble`,
  `strokeKey` = content hash of the chunk); decode still reads v1 and v2. A save joins `InkLayer`'s cached chunks.
  A blob that fails to decode opens the page read-only and is never overwritten.
- `InkLayer.strokes`/`strokesIn`/the grid are main-thread only; render off main from a snapshot. Canvases with a
  viewport (pages, boards) draw through `InkTiles` (512 px bitmaps per power-of-two zoom level, 64 MB budget or a
  quarter of the heap); note blocks and review cells draw directly. Live lasso transforms use `InkTiles.exclude`.
- Pages own `page_objects` (text blocks and pictures, drawn under the ink; `MASK` = tape, drawn over the ink, open/closed
  is view state only) and `page_lines` (recognised text per line, keyed by an order-independent `lineKey` of its stroke
  chunks; corrections stay while the key exists; `page_ink.recognizedText` stays the joined text for search). DB v11.
- A notebook shows an entry's pages as `notebooks.pageMode` says (`PageMode`, DB v13): `FEED` (default) or `SINGLE` (`PageEditor` +
  `InkSurface`, page swipes). The feed (`FeedState`/`FeedCanvas`, pure logic in `input/FeedLayout`, `FeedPages`, `FeedViewport`)
  is one canvas and one `InkInputHandler` for all pages: `pick` decides at the start of a gesture which page it works on
  (`InkTarget`), each page keeps its own `PageEditorState`/`InkLayer`/`InkTiles` behind a `FeedPageViewport`, the tiles share a
  `TilePool`. Only `FeedWindow` (visible ± 1, kept until ± 2, plus pinned pages) is in memory. Undo goes across pages
  (`FeedHistory`). `AutoPage` adds a page after a stroke in the bottom 15 % of the last sheet or a pull past the end, never
  while the last page is empty, never in `ENDLESS`. `PageChrome` (header, floating toolbar, panels) works on `FeedState.active`.
- Notebooks (kind `NOTEBOOK`) hold `sections` → `entries` → pages (`pages.entryId`, `pageIndex` counts within the entry; null for
  diary and boards). DB v12. A live page is one whose page, entry, section and notebook are all not deleted: trashing a section
  or entry flags only its own row (queries use `PAGE_PLACE`/`PLACE_LIVE` in `Daos.kt`). The editor and page grid work within one
  entry (`Repository.openingPages`); edits call `touchOwners`. `autoTitle` entries follow the first recognised line
  (`followFirstLine`); a user's rename clears the flag. Lesson names and numbers are in `LessonTitles`.
  Cover photos are `page-*` media; `SubjectColor` fills (`ui/theme/SubjectColors.kt`) are the same in every style.
- Starting the app for something (`launch/`): `LaunchRequest` (`QuickNote`, `StartLesson`, `OpenPage`) is read from an intent's action/extras;
  `Launch` builds those intents (static shortcuts in `res/xml/shortcuts.xml`, the tile, notifications) and holds the pending request, which
  `MainActivity` posts (onCreate without saved state, onNewIntent) and `MainShell` carries out (`ui/Launches.kt`: a new entry's page over the
  notebooks tab). `QuickNoteActivity` takes `CREATE_NOTE` (Android 14 `ROLE_NOTES`, asked for in settings) and the quick settings tile
  (`QuickNoteTile`): unlocked it hands over to `QuickNote`; over the lock screen it shows one blank page and nothing else of the library,
  the entry is made with the first stroke. Quick notes go to the notebook with `notebooks.quick` («Быстрые заметки», made by `Repository.quickNote`).
- Lesson timetables: `notebooks.schedule` (`LessonSchedule.encode`, "" = none; DB v18 with `quick`). `LessonReminders` keeps one alarm for the
  next lesson of all live, not archived subjects (exact if allowed, else a window in the 10 minutes before; `LessonAlarm`), posts «Начать пару:
  <предмет>» 5 minutes before and remembers what it told of (`Settings.lessonNotifiedUntil`); `Reminders.schedule` sets both alarms.
  «Начать пару» without a notebook takes the lesson on now (`LessonSchedule.current`), else the user picks one.
- Paper in the dark theme (`Settings.darkPaper`, `DarkPaper`): light (default) or inverted — page canvases, the zoom box and thumbnails draw
  through `Modifier.invertedPaper` (`PaperInversion.MATRIX`: lightness turned over, hues kept) with `PagePaint.underInversion()` (the desk is
  put behind the inverted layer); the stroke being written is coloured with `PaperInversion.invert`. Stored ink, exports and print are never
  inverted. `StyleMatrixTest` screenshots the core screens in the 4 styles × light/dark.
- Whole pages are worked on through `NotebookPages` (`repository.notebookPages`): each operation (insert, duplicate, trash, reorder, paper,
  turn, move/copy to another entry) is one transaction and returns a `PageUndo`; the screens call it through `PageActions`, which stores
  open editors first and shows «Отменить» through `LocalUndo`. Pages keep their ids when they move, so card sources, bookmarks and
  outline items go along; copies get new object ids and no cards. A turn rewrites ink, objects, lines, outline and card areas exactly
  (`PageTurn`) and `pages.backgroundTurn`; open editors retire and are made again (`PageEditorState.retire`/`onReopen`).
- Bookmarks (`bookmarks`, one per page, for the whole notebook) and the table of contents (`outline_items`, per entry: page + optional
  area, level 1–3, pure logic in `Outline`) are DB v14. The side panel (`SidePanel`, pinned beside the page from 720 dp) shows
  thumbnails (`PagesPane`, the same as in the page grid), outline and bookmarks. PDF exports carry the outline as PDF bookmarks
  (`PdfOutline`, an incremental update of the file `PdfDocument` wrote; a file it does not understand is left without them).
- Cards remember their source in `source_refs` (П4a wires `PAGE`): one-off cards (from a selection) are free copies,
  the ref only navigates; linked cards (from tape) are owned by the page — read-only fields, mask deleted or page purged →
  card suspended + ref `detached` (undo un-suspends only what the detach suspended), masks moved/copied repoint or get
  new ids. A mask card's fields hold `[mask:<refId>]` (ref id, stable when the mask moves); `CardBlock.Mask` renders the
  page live around the mask (`renderMaskCard`), «Источник удалён» when gone.
- Page screens (`PageChrome`) have a thin header (`EditorHeader`; everything else is in its ⋮ menu) and the floating toolbar
  (`ui/toolbar`: `FloatingToolbar`/`BarState`, pure logic in `BarDock`, `BarSpot`, `BarConfig`, `QuickColors`; place, items and colours
  are in `Settings`). Notes keep `InkToolbar`. The pen calls the bar with a double tap (`PenDoubleTap`: ≤ 300 ms, ≤ 24 dp; `InkInputHandler`
  holds the first tap's dot or erasing back until it is known not to be one — `InkLayer.waiting`, `settle()` adds it at once) or two
  presses of its button (`ButtonDoublePress`, `PenKeys`). The canvas asks the screen through `CanvasCalls`.
- Focus mode (`LocalFocusMode`, four-finger tap): `MainActivity` hides the system bars, `MainShell` the rail, `PageChrome` the rest; left with
  the same tap or «Назад», and with the screen.
- «Только чтение» (`notebooks.readOnly`, `entries.readOnly`, DB v15) is `PageUiState.locked`: nothing is drawn, pen and finger scroll, a tap
  opens tape or an address in a text block (`PageLinks`). `PageEditorState.readOnly` is something else: unreadable ink.
- Page media are `page-<uuid>.jpg|png|pdf` in the media folder (pictures ≤ 2048 px, imported PDFs kept whole as
  backgrounds). The daily purge deletes unreferenced `page-*` files older than 24 h; pages in the trash keep theirs.
  Memory caches are bounded by bytes: tiles 64 MB, pictures min(32 MB, heap/8), PDF backgrounds 48 MB.
- Backgrounds and pictures have their text in `page_texts` (DB v17; `PageTextReader`, `TextLayer`): the PDF text layer (`PageBackgrounds.pdfText`,
  Android 15+) or ML Kit OCR (Play services), keyed by the media file it was read from; search (`NotebookDao.search` → `PageSearchHit.pictureText`)
  and the smart highlighter (`SmartHighlight` through `InkLayer.snapStroke`, `Settings.smartHighlight`) use it. Lines are stored in the background's
  unit square before any turn; `TextLayer.toWorld` places them. Search opened from a page has a `SearchScope` (`Route.Search.pageId/scope`).
- «Добавить поле»: `pages.marginRight`/`marginBottom` (world units) make the sheet larger (`PageGeometry.size(page, …)`, use it rather than
  `landscape` alone); the background box (`PageBackgrounds.box`) and the text column stay. Pages with margins do not turn.
- Exports (`ExportDialog`, `export/ExportChoice`): range, PDF flat / with outline + bookmarks, PNG/JPEG (`PdfExporter.exportPictures`), `ExportLayers`;
  «Печать» goes through `PdfPrint` (PrintManager). «Сканировать» is `rememberScanner` (ML Kit document scanner, else camera + `CropDialog`).
  Word/PowerPoint imports only say «сохраните как PDF» (`OfficeFiles`).
- Files shared out (camera shots, PDF exports in `cache/exports/`) go through the FileProvider authority
  `${applicationId}.files` (`res/xml/file_paths.xml`).
- Eraser mode, size, target and auto-return are remembered per ink section (`Settings.eraser(section)`), apart from the pen tool.
- Pens: `BrushKind` (append only, stored by ordinal; `PEN` = fountain pen, the stock brush) and `InkBrush` (line style, pressure, sharpness,
  nib angle). What differs from the usual follows the points of a v3 chunk as tag-length-value (old readers stop before it; a stroke without
  extras keeps its bytes, so its `strokeKey`). `BrushFamilies` makes the androidx.ink family: finished ink is drawn on software canvases, so no
  colour or opacity may change along a stroke (a pencil's shade is baked into its colour, `PencilShade`); every renderer is made with
  `InkTextures`; `InkBrush.reach` must cover the widest a line gets (tiles). Highlighters are painted under other ink (`PaintOrder`).
- A quick zigzag of a pen over ink erases it (`Gestures`, `Settings.scratchOut`; not markers and highlighters, which go back and forth to fill). A stroke
  held still at its end becomes a clean shape if it looks like one (`Shapes.recognize`, `Settings.heldShapes`), dragged until the pen lifts; the stroke
  keeps `InkStroke.shape` (an extra of its chunk), which the lasso's filter and the recogniser (shapes are no writing) go by.
- «Вставить место» (`ToolKind.SPACE`, `PageSpace`, `InkLayer.beginSpace`) moves everything below a line as one undo step; recognised lines follow it with
  their corrections (`MovedLines`). On a sheet with pages after it, whole lines that no longer fit go to the next page or a new one (`carryOver`, one
  transaction); undoing that step reaches both pages (`InkLayer.hookUndo`).
- Text blocks keep their plain text in `page_objects.text` (search, cards, recognition read it) and their formatting in
  `page_objects.rich` (`RichTextCodec`, DB v16; null = plain, as before): `RichText` (spans, paragraph styles: H1–H3, lists, checklist,
  indent, alignment; font, line spacing, `column`), `MarkdownShortcuts`, `TextFlow`, `Hotkeys` are pure (`input`). Everything draws through
  `blockLayout`/`richLayout` (`RichLayout.kt`: own span classes, list markers in the margin, links of `PageLinks` marked). Blocks are typed
  in `TextEditorPanel` under the page (an EditText, `RichEditor`, so the system spell checker works; tests reach it by its `text-block-field`
  semantics); `PageUiState.textTap` is the block being typed (`openText` stores the one before), and while it is open the canvas works
  with «Текст» (`canvasTool`). «Печатать страницу» is the page's text column: what does not fit goes to the next page's column
  (`PageUiState.flow` → `flowText`). Keyboard shortcuts reach the page screen through `PageKeys.dispatch` (from `MainActivity.dispatchKeyEvent`): a text block's keys
  before its field, the rest only when no view took them (other fields keep digits, PgUp/PgDn, Ctrl+Z/Y).
- The lasso's mode and filter are `LassoSettings` (per ink section). «Снимок» renders the stored page (`renderArea`); a circled place with nothing to select in
  it is `InkLayer.circled`. The zoom box (`ZoomBox`, `ZoomBoxState`) is a second `InkSurface` on the page's layer whose viewport shows `ZoomFrame`; the lines
  of each template are in `PageRows` (keep it in step with `drawTemplate`).
- `ToolSelection.pick` changes the tool (each pen keeps its colour, width and `PenTraits`); never `copy(kind = …)` for that. Smoothing is applied
  to the points once, when a stroke is committed; answers (review, practice) are never smoothed. Pages pass `Settings.pageInput` (`InputPrefs`: the
  pen's button, finger writing — off by default —, the writing hand); other canvases keep the defaults, where a finger writes. Instrumented tests
  run with `WankiTestRunner`, which turns finger writing on.
- Trash: deleting a notebook, board, note, page or diary day only sets `deleted` + `deletedAt`; items stay 30 days
  (`Repository.delete(kind, id)` trashes, `trash()` lists the trash, `restore` brings an item back, `purge` removes it), `purgeExpired` removes the rest for good once a day (`trashPurgedDay`). Lists sort by
  modified/title/created with pinned first (choice remembered per list); page order is rewritten in one transaction
  (`movePage`). Every delete shows the shell snackbar through `LocalUndo`.
- Icons are Material Symbols vector drawables in res/drawable.
- Release builds use R8: anything found by reflection needs a keep rule (`app/proguard-rules.pro`).
- Instrumented tests: run one emulator at a time locally (two at once make Compose screenshots flaky).
  Locally `wanki-phone` runs on port 5558 (`-port 5558`) and `wanki-tablet` on 5556; `emulator-5554`
  belongs to another session. Never run tests on the physical device `320147012717`.

## CI
GitHub Actions builds, runs tests, uploads the debug APK (`wanki-debug-apk`) and runs the smoke
test on phone + tablet emulators; screenshots and logs are pushed to branches
`ci-screenshots-phone` / `ci-screenshots-tablet`.
