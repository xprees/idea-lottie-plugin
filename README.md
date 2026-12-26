# Lottie

<!-- Plugin description -->
Support for <b>Lottie</b> animations in IntelliJ IDEA, WebStorm, Rider and other JetBrains IDEs: Lottie
<code>.json</code> files and <code>.lottie</code> (dotLottie) archives get their own icon and open with a live preview.

<ul>
  <li><b>Lottie JSON</b> opens like SVG: the JSON editor next to a live <b>preview</b>, with <i>Editor</i>, <i>Editor and Preview</i>
      and <i>Preview</i> layouts. The preview follows your edits and keeps the last valid render while the JSON is broken</li>
  <li><b>dotLottie</b> (<code>.lottie</code>, versions 1 and 2) opens in the preview, with pickers for its animations, <b>themes</b>
      and <b>state machines</b>, and a panel listing its manifest and files</li>
  <li>A <b>timeline</b> to scrub through the animation, with playback controls (play/pause, frame stepping, loop, speed), markers
      and per-layer in/out bars</li>
  <li><b>Markers</b>, the named moments and segments your code plays or reacts to, are added, renamed, moved and deleted right on
      the timeline</li>
  <li><b>State machines</b> of interactive dotLottie files run in the preview: see the current state, drive the inputs, fire events,
      watch the event log, add and edit inputs, and edit the state machine as JSON with validation</li>
  <li><b>Optimize</b> Lottie and dotLottie files with a size preview: lossless cleanup, number rounding, hidden layer removal and
      image compression (WebP, JPEG or scaled down), saved as a copy or in place</li>
  <li><b>Code snippets</b> for your app: a <i>Code</i> tab writes the code that loads the animation, plays its markers, reacts to
      them and drives its state machine (inputs with their names and values, custom events), for dotLottie Web, React, Vue,
      Svelte, Solid or Web Component, lottie-web, React Native, Android (View, Compose), iOS or Flutter, guessed from your project's
      build files</li>
  <li><b>Tools for AI agents</b>: with the IDE's MCP server on, agents such as Claude Code or Cursor can read markers, layers,
      palettes and state machines of your Lottie and dotLottie files, and add markers, edit state machine inputs, convert to dotLottie
      2.0, extract and pack, each change undoable</li>
  <li>Playback controls: play/pause, loop, speed, <b>markers</b> (play one segment), zoom, and a checkerboard, light, dark or
      custom background</li>
  <li>The animation's <b>color palette</b> above the preview: click a color to <b>recolor every use at once</b> (fills, strokes,
      gradient stops, keyframes, solid layers, text), in JSON and <code>.lottie</code> files, or save the new color as a dotLottie
      <b>theme</b>; one Ctrl+Z undoes it. In JSON files, <b>color swatches</b> in the gutter open the color picker for a single value</li>
  <li>JSON smarts: validation and completion from the official <b>Lottie JSON Schema</b>, a <b>Structure view</b> of layers, shapes,
      assets and markers, and <b>inlay hints</b> that name Lottie's codes (<code>"ty": 4</code> → Shape, in/out points in seconds, …)</li>
  <li>Code and preview in sync: the layer at the caret is outlined in the preview, and clicking the preview jumps to the layer
      under the mouse</li>
  <li><b>Extract Lottie JSON</b> from a <code>.lottie</code> file and <b>Pack as dotLottie</b> from a JSON file</li>
</ul>

Lottie <code>.json</code> files are recognized by their content (or a <code>*.lottie.json</code> name) and stay JSON files, so
everything the IDE does for JSON keeps working. Settings: <i>Settings › Languages &amp; Frameworks › Lottie</i>.
<!-- Plugin description end -->

Works in JetBrains IDEs based on the IntelliJ Platform **2026.1 and newer** (IntelliJ IDEA, WebStorm, Rider, PyCharm, …, and Android
Studio once it moves to that platform). The plugin is built and tested against the oldest supported IDE (`platformVersion` in
`gradle.properties`, which also gives its `since-build`) and verified against the latest IDEA, WebStorm and Rider releases in CI (the
full version matrix is opt-in: the `full-verify` pull request label or a manual run of the *Build* workflow). It declares no upper
build limit.

## Which files are Lottie

| File | Lottie when |
|---|---|
| `*.lottie` | always: a dotLottie archive (ZIP with `manifest.json` and animations under `a/`, or `animations/` in dotLottie 1.0) |
| `*.lottie.json` | always |
| `*.json` | the content looks like Lottie: the root object has at least five of the Lottie header keys `v`, `fr`, `ip`, `op`, `w`, `h`, `layers`, including `fr`, `ip` and `op`. Only the first 64 KB are read (exporters write these keys first), and the result is cached per file. Turn it off in the settings to use only the `.lottie.json` name |

Lottie JSON files keep the JSON file type: highlighting, formatting, folding and your own JSON schemas still apply. Unsaved edits
count, so a pasted animation becomes Lottie as soon as it looks like one (reopen the file to get the split editor).

## Features

| Area | What you get |
|---|---|
| Preview | The info line under the preview shows the size, frame rate and zoom, and the file size (for `.lottie` also the size of the shown animation's JSON). The end of the toolbar shows the versions in muted text (`Lottie 5.12.1`, or `dotLottie 2 · Lottie 5.7.4`), and the editor tab of a `.lottie` file its dotLottie version (`toggle.lottie · v2`); for a dotLottie 1.0 file the version is followed by a *→ dotLottie 2* link that converts it. Animations don't play when they open (*Play animations when they open* in the settings), and a playing preview pauses when its editor tab is hidden or the IDE window loses the focus. Rendered by the official [dotLottie player](https://github.com/LottieFiles/dotlottie-web) (ThorVG, WebAssembly) in the IDE's embedded Chromium. The player is bundled: nothing is downloaded, and the preview page may not load anything from the network (images or fonts referenced by URL don't show) |
| Split editor | Lottie JSON opens as *Editor and Preview* (configurable); the layout chosen in a file is remembered for that file. Edits reach the preview 300 ms after you stop typing, keeping the current frame and playing state. Invalid JSON shows the parse error with its line and keeps the last valid render |
| dotLottie | Preview only (the file is binary). Toolbar pickers for the animation, theme (`t/`, applied through Lottie slots) and state machine (`s/`, interactive in the preview; URLs a state machine tries to open are blocked). A details panel lists the format version, generator, animations with their initial and scoped themes, themes, state machines and every file with its size |
| Playback | In the timeline header: first/previous/play-pause/next/last frame, loop and speed (0.25×–4×), each with its key in the tooltip. In the toolbar: marker picker (plays the marker's segment; After Effects JSON marker names are shown by name), zoom to fit / actual size / in / out (also Ctrl/⌘ + wheel), background: checkerboard, light, dark or a custom color |
| Timeline | Under the preview: a frame ruler with the playhead, the markers (segments as bars, single-frame markers as flags) and, with *Show Layers in Timeline*, a lane per root layer with its in/out range. Press and drag anywhere to scrub (playback pauses while you scrub and resumes when you let go; Alt for fractional frames), hover for the frame and time, wheel over the ruler to step. Anywhere in the preview (the animation, the timeline, the toolbars; not in text fields): Space to play or pause, ←/→ one frame, Shift+←/→ ten, Ctrl+←/→ (⌘←/→ on macOS) or Home/End for the first and last frame, L to turn looping on or off. Double-click a marker to play only its segment; click a layer to select it (in JSON files the caret jumps to it and the preview outlines it) |
| State machines | A *State machine* tab next to the dotLottie details: the current state and player status, every input with its live value (a checkbox, a text field or *Fire*), reset to the initial value, and a log of transitions, input changes and custom events. Clicking or hovering the preview drives the machine's interactions. Inputs are added, edited and deleted from the panel (renaming updates every guard and action that uses the input); each change is one undoable edit of the archive. *Edit State Machine as JSON* opens `s/<id>.json` in a JSON editor with the bundled state machine schema and an inspection for unknown states, inputs, animations, markers, themes and layers; valid edits are written back to the archive. Each input and the custom events have a *Copy Code* button with the call for the Code tab's platform (dotLottie web when that platform has no state machines). A *Graph* view next to the inputs draws the states, the transitions with their guards and the global state, and follows the running machine (current state and its transitions highlighted); in IDEs with *Diagrams* (IntelliJ IDEA Ultimate and other commercial IDEs) *Open as Diagram* shows it with the IDE's diagram engine (layouts, zoom, export) |
| Markers | Markers are edited on the timeline, in JSON and `.lottie` files alike (in a `.lottie`, those of the animation shown): right-click the markers lane or any layer row to add a marker at that frame or at the playhead, and a marker to rename it, move its start or end to the playhead or delete it; drag a marker's edge to change its range (a single-frame marker becomes a segment). *+* in the timeline header adds one at the playhead. Each edit is one undoable change (Ctrl+Z); marker names must be unique |
| Palette | The distinct colors of the animation (fills, strokes, gradient stops, solid layers, text, color effects and the color slots they use) as swatches above the preview, with their uses in the tooltip. **Click a swatch to recolor it everywhere**: a color picker (with opacity and recent colors) changes every use at once, static values, every keyframe of that color and gradient stops alike, each in the file's own number format. In JSON files only the numbers change, so the layout stays; in `.lottie` files the animation shown is changed. For dotLottie 2.0 files the dialog can instead **save the color in a theme** (an existing one or a new one): the recolored fills, strokes and effect colors become slots of the animation (its own colors as their defaults, so it looks the same without the theme) and the theme gets a `Color` rule for each, animated colors as keyframes with their easing; gradients, solid layers and text can't be set by a theme and keep their color. With a theme selected the palette shows the theme's colors. Either way it is one undoable change (Ctrl+Z, also with the focus in the preview). Alt+click (or *Go to Next Use* in the context menu) walks the caret through the places the color is defined in JSON files; the menu also copies it as hex or as a Lottie array. **Hovering a swatch** shows where the color is used: its shapes are outlined, or, with *Dim the other colors* in the settings, everything else is veiled (outline is the default, so every color stays visible while you pick a new one). For dotLottie 1.0 files the theme option is disabled with a note to convert the file to 2.0 first |
| Color swatches | In JSON files, a gutter swatch next to every color value: `[r, g, b(, a)]` arrays of fills, strokes, text, color effects and slots, and the `"#rrggbb"` of solid layers. Clicking it opens the color picker; the new color is written back in the file's own form (0..1 components, or 0..255 for old exports; alpha kept when present). Positions, scales and other number triples get no swatch |
| Schema | Validation and completion from the [Lottie Animation Community](https://lottie.github.io/lottie-spec/) JSON Schema (bundled), applied automatically to Lottie files |
| Structure view | The composition (size, frame rate, duration), its layers by name with type, index, in/out points, parent, matte and hidden state, shapes and groups, assets (precompositions with their layers, images), markers and slots |
| Inlay hints | Layer and shape types (`"ty": 4` → Shape, `"ty": "fl"` → Fill), blend and matte modes, parent layer names, in/out/start points and keyframe times in seconds, and the layer's type and name in front of each layer object, visible when it is folded. Toggle in the settings or *Settings › Editor › Inlay Hints › Values › Lottie* |
| Sync | The root layer at the caret (or selected in the Structure view) is outlined in the preview, following it frame by frame; a caret in a keyframe shows its frame while paused; clicking the preview moves the caret to the topmost layer under the mouse |
| Code | A *Code* tab (`.lottie` side panel; *Code Snippets* in the toolbar of JSON previews) with code that uses this animation in an app: for the web players a whole component (typed TypeScript, or JavaScript when the project has no `tsconfig.json`; switch next to the platform) that loads the file, keeps the player instance (Vue: `useTemplateRef<DotLottieVueInstance>('player')`), plays each marker by its name and keeps track of the marker playback is in; elsewhere the setup and code that follows the markers where the runtime reports the playback position. Then playing each marker by its name, starting the state machine, setting each input (with its live value while the machine runs) and listening to the custom events the machine sends. The snippets follow edits to markers and inputs. Platforms: dotLottie Web, React, Vue, Svelte, Solid and Web Component, lottie-web, dotLottie React Native, lottie-react-native, dotLottie Android (Compose and View), Lottie Android and Compose (Airbnb), dotLottie iOS, Lottie iOS (Airbnb), dotLottie Flutter and lottie (Flutter); runtimes without state machines get marker code only. The platform is guessed from the project's build files (`package.json`, Gradle files and version catalogs, `Package.swift`/`Package.resolved`/`Podfile`, `pubspec.yaml`): a Lottie dependency first, else the kind of project. A platform picked in the tab overrides the guess for that project. The timeline's marker menu has *Copy Code to Play* for the same platform. *Copy prompt for an AI agent* copies a prompt with the file, the player, the markers with their frames, the state machine with its inputs and custom events and the generated component, for a coding agent to integrate the animation into the project |
| Optimize | *Optimize Lottie…* (context menu, editor tab menu, preview toolbar) makes Lottie JSON and `.lottie` files smaller. The dialog shows the current size and, live as options change, the size after each step and in total (and for JSON the size as a `.lottie`). **Lossless cleanup**: minified JSON, no editor-only data (match names and property indexes are kept when the animation has expressions), unused assets and archive images, empty groups, keyframes that never change, default values and duplicate images. **Rounding** to 0–5 decimals (keyframe times, colours and easing keep at least 3). **Hidden layers** (opt-in): hidden layers and layers never on screen, keeping parents, track mattes and layers named by expressions, themes or state machines. **Images** (opt-in): scaled down to 1–3× the size they are drawn at and re-encoded as PNG/JPEG, JPEG (opaque images) or WebP; WebP is encoded in the IDE's embedded browser, no native library. **Compare Frames** renders 8 evenly spaced frames of each animation before and after with the preview's player and reports the frame that changed most, side by side; *Optimize in Place* runs it first (can be turned off) and asks before writing when more than 0.5% of a frame's pixels change visibly. *Save as Copy* writes `name.optimized.json` / `.lottie`; *Optimize in Place* is one undoable change (one Ctrl+Z). Markers, slots, layer names and indexes, and the manifest, themes and state machines of a `.lottie` are kept |
| Actions | *Extract Lottie JSON* (`.lottie` context menu, editor tab menu, preview toolbar): writes the animation next to the archive with its images embedded as data URIs, and opens it. *Pack as dotLottie* (Lottie JSON): creates a dotLottie 2.0 file with the animation and the images it embeds or references next to it (stored under `i/`), and opens it. *Convert to dotLottie 2.0* (dotLottie 1.0 files, also several selected in the Project view at once, the *→ dotLottie 2* link in the preview toolbar, and a banner over their editor that can be closed or turned off): rewrites the file in the 2.0 layout and manifest in place, as one undoable change; 1.0 playback settings and descriptive fields that 2.0 has no place for are listed in a notification. In Rider they are in the Solution Explorer menu |
| Diffs | Diffs of Lottie JSON and `.lottie` files (Git and other VCS diffs, *Local History*, *Compare Files*, also a JSON file against a `.lottie`) open in the **Lottie preview** viewer: both versions play in sync with the preview's player, **side by side**, as the **difference** (pixels that differ in a highlight color over a faint copy of the new version) or as an **overlay** (the new version half transparent over the old one). The timeline's *Changed pixels* lane marks how much each frame differs (up to 150 frames compared), the status shows the share of pixels that differ at the current frame, and the toolbar plays, steps, loops and picks the animation of a `.lottie` with several. An added or deleted file shows the version there is. The diff's own viewer switcher changes to the text viewers and remembers the choice: for `.lottie` files *dotLottie contents* shows the archive as text instead of "binary files differ" (the manifest, animations, state machines and themes pretty-printed, images and fonts as size and hash, under a summary of the entries changed, added and removed); the binary viewer stays in the list |
| Themes | A *Themes* tab for dotLottie 2.0 files: the themes with their rules; selecting one shows it in the preview. Add an empty theme, duplicate, rename (the manifest, the animations that list it and state machine `SetTheme` actions follow) and delete; double-click a rule to change its color (keyframed colors keep their animation), number or text, or remove it. Each change is one undoable edit. Recolor a palette color into a theme to add rules |
| Slots | A *Slots* tab when the animation has slots (JSON files and `.lottie` alike): each slot with its kind, default value and how many properties use it. Double-click to change a color (color picker with opacity), number, vector or text, or to embed another PNG/JPEG for an image slot; in JSON files only the value changes. Each change is one undoable edit. Animated slot values are shown but not edited here |
| Export | *Export Animation…* (preview toolbar) saves the animation shown, with the selected theme: one frame as **PNG**, or the whole animation or a marker's segment as an animated **GIF** (looping, transparency kept) or **WebM** video, at a size and frame rate you choose, over a transparent or solid background. Frames are rendered by the preview's player in the embedded browser |

## Tools for AI agents (MCP)

When the IDE's MCP server is on (*Settings › Tools › MCP Server*), agents connected to it get these tools, so
you can ask them "which markers does `loader.json` have?", "add a `hovered` input to the toggle state machine" or "convert all
`.lottie` files in `assets/` to dotLottie 2.0":

| Tool | What it does |
|------|--------------|
| `lottie_describe` | Size, frame rate, frames and duration, markers, layers (name, type, in/out, parent), slots and the color palette of a Lottie JSON file or an animation of a `.lottie` file |
| `dotlottie_describe` | Version, manifest, animations, themes, state machines and the files of a `.lottie` file |
| `dotlottie_state_machine` | States, transitions, inputs, interactions and custom events of a state machine, its broken references, and the code that drives it for the project's player |
| `dotlottie_check` | References of state machines that point nowhere (inputs, states, animations, markers, themes, layers) |
| `lottie_add_marker`, `lottie_remove_marker` | Add or remove a named marker |
| `dotlottie_add_input`, `dotlottie_rename_input`, `dotlottie_delete_input` | Edit state machine inputs; renaming updates every guard and action |
| `dotlottie_convert_to_v2` | Convert a dotLottie 1.0 file to 2.0 in place |
| `lottie_extract`, `lottie_pack` | Write an animation of a `.lottie` file as JSON next to it, or pack a JSON file as `.lottie` |
| `lottie_render_frame` | Render a frame (or a marker's first frame) to a PNG with the preview's player, at a size, background and dotLottie theme, so the agent can look at it; saved in the temporary folder or at a path in the project. Needs JCEF |
| `lottie_export` | An animated GIF or WebM video of the animation, a marker's segment or a frame range (fps, size, background, dotLottie theme) |
| `lottie_code` | The code that uses the animation in an app, as the *Code* tab writes it: component, markers, state machine, inputs and events, for the project's player or a given one; optionally the integration prompt |
| `lottie_recolor` | Change every use of a color, as one undoable change; for dotLottie 2.0 files optionally into a theme (created when missing), so agents can add a dark mode or brand variants |
| `lottie_optimize` | Optimize a file (lossless cleanup, rounding, optional hidden layer removal), saved as a copy or in place (undoable), with the size per step |

Paths are relative to the project, and files outside it are refused. Reads include unsaved editor changes. Each edit is one undoable
change of the file (JSON files are saved, so agents reading them from disk see it); extract and pack only create new files next to
the original.

## Markers as events for your code

Lottie has no separate event track: **markers** are how an animation names moments and segments for the code that plays it. A
marker is an entry in the root `markers` array, `{"cm": "hit", "tm": 15, "dr": 10}`: a name, a start frame and a duration (0 for a
single moment). Add them on the timeline, then refer to them by name in code. The *Code* tab of the preview writes that code for the animation you
have open, for the platform your project uses; the calls look like this:

| Runtime | Play a marker's segment |
|---|---|
| dotLottie web (`@lottiefiles/dotlottie-web`) | `dotLottie.setMarker('hit'); dotLottie.play();` |
| lottie-web | `animation.goToAndPlay('hit', true);` |
| Lottie Android | `animationView.setMinAndMaxFrame("hit")` |
| Lottie Compose | `LottieClipSpec.Marker("hit")` as the `clipSpec` of `animateLottieCompositionAsState` |
| Lottie iOS | `animationView.play(fromMarker: "hit", toMarker: "outro")` |

To *react* when playback reaches a marker, compare the current frame with the marker's range in the player's frame callback (for
example dotLottie web's `frame` event, which carries `currentFrame`, together with `dotLottie.markers()`, which gives each marker's
`start` and `end`), or play the marker's segment and wait for the `complete` event. The *Code* tab writes this for you: its web
components keep the current marker in reactive state and switch over the marker names. The names you give markers are the names your code uses, so the timeline refuses duplicates.

## State machine inputs and events

Interactive dotLottie files (format 2.0) carry state machines in `s/`: states that play animations or segments, transitions guarded by
**inputs**, and actions that change inputs or fire **custom events**. Inputs are the API between the animation and your code: your code
sets them, and the animation reports back through events. The *State machine* tab runs the machine in the preview so you can try
both directions, and the *Code* tab (or *Copy Code* next to an input) gives the matching calls for your platform, with the machine's
own ids, input names, values and event names. For dotLottie web, for example:

```js
dotLottie.stateMachineLoad('toggle');
dotLottie.stateMachineStart();
dotLottie.stateMachineSetBooleanInput('isOn', true);
dotLottie.stateMachineSetNumericInput('clicks', 3);
dotLottie.stateMachineFireEvent('reset');
dotLottie.addEventListener('stateMachineCustomEvent', (event) => {
  if (event.eventName === 'switched-on') { /* react */ }
});
```

## Settings

*Settings › Languages & Frameworks › Lottie*:

| Setting | Default |
|---|---|
| Recognize Lottie animations in `.json` files by their content | on |
| Lottie JSON files open as | Editor and Preview |
| Background | Checkerboard |
| Play animations when they open / Loop playback | off / on |
| Pause when the IDE window loses focus | on |
| Show color swatches in the gutter | on |
| Show inlay hints for Lottie codes | on |
| Sync the editor and the preview | on |
| Hovering a palette color | Outline where it is used (or: dim the other colors, show nothing) |
| Offer converting dotLottie 1.0 files to 2.0 in a banner | on |

## Known limitations

- The preview needs JCEF. In an IDE runtime without it (some remote development clients) the preview shows a notice and the text
  editor keeps working.
- Images and fonts referenced by URL aren't loaded (the preview never accesses the network). Embedded images and images inside
  `.lottie` archives work.
- Gradient stops appear in the palette but have no gutter swatch: a gradient is one array holding every stop.
- Layer outlining and picking work on root layers of JSON files. A layer is found by rendering it alone, so a layer that is only
  visible through effects of other layers may not be found.
- State machines are edited as JSON (with schema and checks) and through their inputs; there is no graphical editor of states and
  transitions.
- Themes made by recoloring set fills, strokes and effect colors. Gradients, solid layer colors and text colors can only be
  recolored in the animation itself.

## How it works

The file types and editors are thin: Lottie JSON keeps the JSON language, and a `FileEditorProvider` wraps the platform's text editor
in a `TextEditorWithPreview` when the sniffer (`detect/LottieSniffer`) recognizes the file. The preview is a JCEF page
(`src/main/resources/web/`) served from a private origin (`https://lottie-preview.invalid/`) that the plugin answers itself: the page,
the player and the animation bytes. The page runs `@lottiefiles/dotlottie-web` and talks to the IDE through a `JBCefJSQuery` bridge.
Layer outlining and picking render one layer alone (the other layers made transparent) on an offscreen canvas and read its pixels.

The model code (`json/`, `detect/`, `dotlottie/`, `palette/`, `model/`) has no IntelliJ dependencies: a small JSON reader/writer, the
dotLottie archive reader and writer, and the color scanner shared by the palette and the gutter swatches.

## Building

```shell
./gradlew buildPlugin     # build/distributions/lottie-<version>.zip
./gradlew runIde          # a sandbox IDE with the plugin
./gradlew test
./gradlew verifyPlugin    # JetBrains Plugin Verifier against IDEA, WebStorm and Rider
```

The build downloads the pinned player (`@lottiefiles/dotlottie-web`) and schema (`@lottie-animation-community/lottie-specs`) from
the npm registry and checks them against the integrity hashes in `gradle.properties`; no binaries are committed. To update one, change
its version and integrity there (`npm view <package>@<version> dist.integrity`), and update `THIRD_PARTY_NOTICES.md` and the changelog.

### Versions and releases

The plugin version is `major.minor.patch`, derived from git tags:

- **Tagged commit:** the tag is the version (`0.1.3`, `v0.1.3`, or `0.2.0-beta.1`, whose suffix selects the Marketplace channel: no suffix = stable, `-beta.N` = beta).
- **Any other build:** `major.minor` come from `pluginVersionMajor` / `pluginVersionMinor` in `gradle.properties` (the `PLUGIN_VERSION_MAJOR` / `PLUGIN_VERSION_MINOR` environment variables override them; fallback `0.1`), and the patch is the next free one: the highest existing `major.minor.N` tag plus one, or `0` if there is none.
- `-PpluginVersion=x.y.z` overrides everything.

**On every merge to `master`**, once build, tests and plugin verification are green, the *Build* workflow tags the merge commit with the next version and creates a draft GitHub release for that tag. Major and minor come from the repository variables `PLUGIN_VERSION_MAJOR` and `PLUGIN_VERSION_MINOR` (*Settings → Secrets and variables → Actions → Variables*); if they are not defined, the values in `gradle.properties` are used. The patch increases automatically.

The draft release already has the built plugin attached: `lottie-<version>.zip`, plus `lottie-<version>-signed.zip` when the signing secrets (`CERTIFICATE_CHAIN`, `PRIVATE_KEY`, `PRIVATE_KEY_PASSWORD`) are configured. That zip is also what you upload by hand for the very first Marketplace release.

To start a new line (say `0.2`), change the two variables; the next merge is tagged `0.2.0`. To ship a build, publish its draft release: the *Release* workflow then builds that exact tag, signs it and publishes it to the Marketplace (`PUBLISH_TOKEN` secret). Signing and publishing are refused for builds that aren't from a tag. For a beta, edit the draft's tag before publishing (e.g. `0.2.0-beta.1`).

## Contributing

Bug reports, fixes and features are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) explains how to set up the project, the coding
and testing guidelines, and how pull requests are reviewed. Please follow the [Code of Conduct](CODE_OF_CONDUCT.md), and report
security problems privately as described in [SECURITY.md](SECURITY.md).

## License

Apache-2.0, see [LICENSE](LICENSE). The bundled player and schema are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
"Lottie" is used here only to name the file format; the plugin is not affiliated with Airbnb, LottieFiles or the Lottie Animation
Community. The plugin and file icons are original artwork made for this plugin and licensed with it under Apache-2.0; they are not
the Lottie, LottieFiles or dotLottie logos.
