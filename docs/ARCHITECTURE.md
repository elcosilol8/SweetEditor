# SweetEditor Compose — arquitectura propia (rotalexdev)

> Estado: diseño v1, sin publicar. Fecha: 2026-12-31.
> **Estado vigente (2027-01-01, decisión de la dueña): sin motor Kotlin y
> sin fallback en ningún target.** El core MIT compilado es el único editor
> en todos los targets: Android/JVM vía JNI, iOS vía cinterop (librería
> estática) y JS/Wasm vía el módulo C ABI compilado con Emscripten, cargado
> con `preloadSweetEditorCore` tras un placeholder; si la carga o la sesión
> fallan, la vista muestra un estado de error, nunca un editor degradado.
> `SweetEditorState` es solo snapshot/decoraciones/completion/search
> sincronizado desde la sesión del core, y `BasicSyntaxProvider` /
> `BraceFoldProvider` son solo inputs de decoración (spans/rangos de fold)
> para el core. Esto reemplaza toda mención histórica de este documento a
> fallback pure-Kotlin, `EditorEngine`/`KotlinEditorEngine`, render en
> Kotlin, read-only v1 y targets solo Android/JVM; el resto del documento
> se conserva como registro de diseño.
>
> Licencia del wrapper: **Apache-2.0**. Core nativo de terceros: **MIT** (atribución obligatoria, ver §15).
> Regla dura: **cero código de `lumkit`** — ni fuentes, ni API copiada, ni nombres de paquetes suyos.
> Este documento diseña un wrapper propio sobre la C API pública del core MIT.
> Los símbolos exactos de esa C API deben verificarse contra el header del core fijado por commit antes de escribir el JNI (§8.1); todo lo demás está aislado tras una interfaz propia para que esa verificación no mueva la API pública.

## 0. Conclusión

| Decisión | Elección |
|---|---|
| Qué es | Librería KMP (Android, JVM, iOS, JS, Wasm) editable, renderizada en Compose Canvas desde el core compilado |
| Qué no es | Un IDE, un fork de lumkit, un port de su API, un editor Kotlin propio |
| Motor | Core MIT compilado en todos los targets (JNI Android/JVM, cinterop iOS, Emscripten C ABI JS/Wasm); **sin fallback** |
| Render | Un solo renderer Compose Canvas que pinta el `CoreRenderModel` del core compilado, sin re-derivar layout en Kotlin |
| Superficie v1 | Syntax highlight, folding, selección, copiar, scroll, zoom de fuente, tabs por archivo (integración, no widget impuesto) |
| Autocomplete | Arquitectura de provider definida y **apagada** en v1 (`enabled = false`, sin UI, sin invocación) |
| Publicación | GitHub Packages primero, Maven Central después; gratis; **no publicar en esta etapa** |
| Consumidores | Lutter y anything-preview, vía estado por archivo, sin acoplamiento a ninguno de los dos |

La idea central vigente: **el core compilado es el único editor**; Kotlin solo aporta la API Compose, el snapshot/decoraciones y los inputs de decoración. Si el core no carga en una plataforma, eso es un error visible de empaquetado, no un modo degradado silencioso.

---

## 1. Alcance v1 y no-objetivos

### 1.1 Dentro de v1

- Mostrar un documento de texto/código, **read-only**: sin edición, sin IME, sin cursor de inserción.
- Syntax highlighting por spans (el coloreo lo decide un provider; el renderer solo pinta).
- Code folding: colapsar/expandir rangos, gutter con indicadores, líneas ocultas fuera del layout.
- Selección de texto (mouse y touch), selección por palabra/línea, copiar al portapapeles, `Ctrl/Cmd+C`, `Ctrl/Cmd+A`.
- Scroll vertical/horizontal, scrollbars propias o del host, números de línea, línea actual resaltada opcional.
- Zoom de tamaño de fuente (pinch en Android, `Ctrl+rueda` / `Ctrl +/-` en desktop) sin re-layout completo innecesario.
- Integración **tabs-per-file**: un estado de editor por archivo, retenido al cambiar de tab (scroll, selección, folds).
- Temas claro/oscuro definidos por el host (tokens, no colores hardcodeados).
- Core compilado en todos los targets; sin fallback Kotlin.

### 1.2 Fuera de v1 (explícito, no diferido en silencio)

| Fuera | Por qué | Cuándo |
|---|---|---|
| Edición de texto / IME / undo | Read-only es el caso real de Lutter/anything-preview hoy; editar exige otra superficie de correctness | v2, tras v1 estable |
| Autocomplete activo | Arquitectura sí, comportamiento no (§10) | v2 con edición |
| iOS / macOS nativo / Wasm / JS | Sin core nativo verificado ahí; el fallback Kotlin deja la puerta abierta | Cuando haya demanda y CI |
| LSP, diagnósticos, go-to-definition | Es capa del host (Lutter), no del widget | Nunca en el core; provider opcional |
| Minimap, breadcrumbs, find/replace UI | UI del host; el widget expone primitivas | Host |
| Guardado / file I/O | El widget recibe texto, no rutas | Nunca |

### 1.3 Principios

1. **API propia y chica.** Todo lo público pasa por `explicitApi()`; lo interno es `internal`.
2. **Render model del core** (`CoreRenderModel`), decodificado y testeable sin Compose.
3. **Core compilado obligatorio en runtime.** Si no carga, estado de error visible; nunca fallback.
4. **Sin dependencias pesadas.** Compose + coroutines; nada más en runtime.
5. **Determinismo:** mismo texto + mismo tema + mismo ancho ⇒ mismo `CoreRenderModel` del core.
6. **El host manda:** tema, fuente, tabs, portapapeles y ciclo de vida son del host; la librería no impone Material ni navegación.

---

## 2. Módulos y paquetes

Paquete raíz: `io.github.rotalexdev.sweeteditor`. GroupId Maven: `io.github.rotalexdev`. Artefactos `sweeteditor-*`.

```
sweeteditor-compose-rotalexdev/
├── sweeteditor-core/            # modelo, estado, providers, motor Kotlin (commonMain)
├── sweeteditor-compose/         # Canvas renderer + composables (commonMain, Compose Multiplatform)
├── sweeteditor-native/          # JNI Android + desktop JVM sobre la C API MIT
├── sweeteditor-highlight/       # highlighters built-in (Kotlin, XML, JSON, …) — opcional
├── sweeteditor-test/            # fakes, goldens helpers, render-model assertions
└── sample/                     # app Android + desktop de ejemplo (no se publica)
```

| Módulo | Targets | Depende de | Se publica |
|---|---|---|---|
| `sweeteditor-core` | `android`, `jvm` (desktop) | coroutines | Sí |
| `sweeteditor-compose` | `android`, `jvm` | `core`, Compose UI/Foundation | Sí |
| `sweeteditor-native` | `android` (AAR con `.so`), `jvm` (jar con nativos por OS/arch) | `core` | Sí |
| `sweeteditor-highlight` | `android`, `jvm` | `core` | Sí |
| `sweeteditor-test` | `android`, `jvm` | `core` | Sí (test scope) |
| `sample` | — | todos | No |

Reglas de dependencia (verificables en CI):

- `core` **no** depende de Compose ni de JNI. Si un tipo de Compose entra a `core`, el build falla (test de arquitectura o revisión de dependencias).
- `compose` **no** depende de `native`: recibe un `EditorEngine` ya construido. Así el fallback no es un camino de segunda clase.
- `native` implementa la misma interfaz que el motor Kotlin; nadie fuera de `native` conoce JNI.
- `highlight` es prescindible: un host con su propio highlighter (p. ej. el de Lutter) no lo incluye.

### 2.1 Paquetes

```kotlin
io.github.rotalexdev.sweeteditor.core            // documento, estado, selección, folds
io.github.rotalexdev.sweeteditor.core.model      // RenderModel y piezas
io.github.rotalexdev.sweeteditor.core.engine     // EditorEngine, KotlinEditorEngine
io.github.rotalexdev.sweeteditor.core.provider   // SyntaxProvider, FoldProvider, CompletionProvider
io.github.rotalexdev.sweeteditor.compose         // SweetEditorView, SweetEditorState (UI)
io.github.rotalexdev.sweeteditor.compose.theme   // SweetEditorTheme, tokens
io.github.rotalexdev.sweeteditor.native          // NativeEditorEngine, loader (API mínima)
io.github.rotalexdev.sweeteditor.highlight       // highlighters built-in
```

`io.github.rotalexdev.sweeteditor.native` expone solo la factory y el diagnóstico de carga; las clases JNI son `internal` (en Android, `internal` + ofuscación del consumidor no debe romper JNI: registrar métodos con `RegisterNatives` en `JNI_OnLoad`, no depender de nombres mangled por paquete — ver §8.4).

---

## 3. Modelo de datos (core)

### 3.1 Documento

Inmutable por versión. Read-only simplifica todo: no hay mutaciones, solo reemplazo de documento.

```kotlin
public class EditorDocument private constructor(
    public val text: String,
    public val version: Long,
    public val languageId: String?,
) {
    public val lineCount: Int
    public fun lineStart(line: Int): Int          // offset absoluto
    public fun lineLength(line: Int): Int         // sin terminador
    public fun offsetAt(line: Int, column: Int): Int
    public fun positionAt(offset: Int): TextPosition
    public companion object {
        public fun of(text: String, languageId: String? = null): EditorDocument
    }
}

public data class TextPosition(public val line: Int, public val column: Int) // 0-based, column en UTF-16 code units
public data class TextRange(public val start: Int, public val end: Int)     // offsets, [start, end)
```

Decisiones:

- **Offsets en UTF-16 code units** (lo que usa Kotlin/JVM y Compose). La conversión a bytes UTF-8 ocurre solo en la frontera JNI (§8.3), nunca en la API.
- Índice de líneas construido una vez por documento (`IntArray` de inicios). Para archivos grandes, construcción perezosa por bloques queda como optimización interna, no API.
- `version` monótona por estado: invalida caches de spans, folds y render sin comparar strings.

### 3.2 Selección

```kotlin
public data class Selection(
    public val anchor: Int,   // offset fijo
    public val active: Int,   // offset que se mueve
) {
    public val range: TextRange get() = TextRange(minOf(anchor, active), maxOf(anchor, active))
    public val isEmpty: Boolean get() = anchor == active
}
```

V1: selección única. Multi-cursor/multi-selección queda fuera; el tipo no lo impide a futuro si se introduce `List<Selection>` en el estado sin romper `Selection`.

### 3.3 Folding

```kotlin
public data class FoldRange(
    public val startLine: Int,   // línea que queda visible (la del `{`)
    public val endLine: Int,     // última línea oculta al colapsar, inclusive
    public val kind: FoldKind = FoldKind.Block,
)
public enum class FoldKind { Block, Comment, Imports, Region }
```

- Los rangos los produce un `FoldProvider` o el motor nativo; el estado guarda el conjunto de `startLine` colapsados.
- Rangos solapados/anidados: válidos; colapsar el padre oculta todo, el estado de los hijos se conserva.
- Una línea es visible si ningún fold colapsado la cubre (salvo su `startLine`).

### 3.4 Spans de sintaxis

```kotlin
public data class StyleSpan(
    public val range: TextRange,
    public val token: TokenType,
)
public enum class TokenType {
    Plain, Keyword, StringLiteral, NumberLiteral, Comment, Annotation,
    TypeName, FunctionName, PropertyName, Operator, Punctuation, Error,
}
```

El provider emite **tipos semánticos**, no colores. El tema mapea `TokenType → color`. Esto permite tema claro/oscuro sin re-highlight y goldens estables entre temas.

---

## 4. Render model — el contrato central

El renderer Compose consume solo esto. Ni el motor nativo ni el Kotlin pintan; ambos producen el mismo modelo.

```kotlin
public class RenderModel(
    public val documentVersion: Long,
    public val lines: List<RenderLine>,        // solo líneas visibles
    public val totalVisibleLines: Int,
    public val maxLineWidthPx: Float,
    public val lineHeightPx: Float,
)

public class RenderLine(
    public val lineIndex: Int,                 // índice real en el documento
    public val runs: List<RenderRun>,
    public val foldState: FoldIndicator,       // None | Expanded | Collapsed
    public val hiddenLineCount: Int,           // >0 si está colapsada
)

public class RenderRun(
    public val text: String,
    public val token: TokenType,
    public val xPx: Float,                     // posición ya medida
    public val widthPx: Float,
    public val startOffset: Int,               // para hit-testing y selección
)

public enum class FoldIndicator { None, Expanded, Collapsed }
```

Propiedades del contrato:

- **Solo viewport + margen:** el modelo cubre las líneas visibles ± un margen configurable (p. ej. 20 líneas), no el archivo entero. Archivos de 100k líneas no generan modelos de 100k líneas.
- **Posiciones pre-medidas** por el `TextMeasurer` (§7): el Canvas no mide en el camino caliente, solo dibuja runs y rects de selección.
- **Hit-testing inverso:** de `(x, y)` a offset usando `xPx/widthPx/startOffset` de los runs de esa línea; búsqueda binaria por línea.
- Inmutable y comparable: base de los tests golden y de la equivalencia nativo↔Kotlin (§12).

Flujo:

```
EditorDocument + providers ──► EditorEngine.layout(request) ──► RenderModel ──► Canvas
        ▲                              │
        └── estado (scroll, folds, selección, fuente, ancho) ───┘
```

`LayoutRequest` lleva: documento, rango de líneas pedido, ancho disponible, métricas de fuente, folds colapsados, spans ya calculados. El engine no lee estado global ni Compose.

---

## 5. API pública

### 5.1 Estado (core, sin Compose)

```kotlin
public class SweetEditorState(
    initialDocument: EditorDocument,
    syntaxProvider: SyntaxProvider? = null,
    foldProvider: FoldProvider? = null,
    engine: EditorEngine = KotlinEditorEngine(),   // o NativeEditorEngine si el host lo pide
) {
    public var document: EditorDocument          // reemplazar = nueva versión, resetea selección/folds según política
    public val selection: StateFlow<Selection?>
    public val collapsedFolds: StateFlow<Set<Int>>
    public val scroll: StateFlow<ScrollState>     // firstVisibleLine + offsetPx + scrollXPx
    public fun select(range: TextRange)
    public fun selectAll()
    public fun clearSelection()
    public fun toggleFold(startLine: Int)
    public fun expandAllFolds(); public fun collapseAllFolds()
    public fun scrollToLine(line: Int)
    public fun selectedText(): String?
    public fun close()                            // libera recursos nativos si los hay; idempotente
}
```

- Estado observable con `StateFlow` (core no depende de Compose snapshot; el módulo compose lo adapta con `collectAsState`).
- `close()` obligatorio en el contrato aunque el motor Kotlin no haga nada: el host lo llama al cerrar la tab y el nativo libera su handle. Sin `close()`, fugas nativas silenciosas.
- Reemplazo de documento con política explícita: `DocumentReplacePolicy.Reset` (default) o `PreserveView` (mantiene scroll/folds si el texto es “el mismo archivo recargado”, clamp a rangos válidos).

### 5.2 Composable principal

```kotlin
@Composable
public fun SweetEditorView(
    state: SweetEditorState,
    modifier: Modifier = Modifier,
    theme: SweetEditorTheme = SweetEditorTheme.Dark,
    fontFamily: FontFamily = FontFamily.Monospace,
    fontSize: TextUnit = 13.sp,
    showLineNumbers: Boolean = true,
    softWrap: Boolean = false,
    onCopy: ((String) -> Unit)? = null,   // default: portapapeles del sistema
)
```

- Sin Material: solo Compose Foundation/UI. El host envuelve con su tema.
- `softWrap = false` en v1 por defecto; wrap es layout extra (líneas visuales ≠ líneas lógicas) y entra solo si un consumidor lo pide, tras su propio diseño de hit-testing.
- Accesibilidad: semantics con el texto visible, acción de copiar, descripción de línea; selección anunciable. No es opcional para publicar.

### 5.3 Providers

```kotlin
public fun interface SyntaxProvider {
    public suspend fun spans(document: EditorDocument): List<StyleSpan>
}
public fun interface FoldProvider {
    public suspend fun folds(document: EditorDocument): List<FoldRange>
}
```

- `suspend` porque highlight de archivo grande no va en el hilo de UI; el estado cancela el trabajo de versiones viejas.
- Errores de un provider no tumban el widget: spans vacíos / sin folds + diagnóstico opcional vía callback del host. Nunca excepción propagada al Canvas.
- Built-ins en `sweeteditor-highlight`: Kotlin, XML, JSON, Markdown básico. Tokenizadores propios, simples, sin gramáticas externas pesadas en v1.

### 5.4 Lo que la API no expone

Handles nativos, punteros, offsets en bytes, clases JNI, el `RenderModel` como requisito para usar el widget (es público para tests/hosts avanzados, no obligatorio), ni ningún tipo de lumkit.

---

## 6. Renderer Compose Canvas

Un solo `Canvas` (o `drawBehind` sobre un `Box` con gesture detectors) que dibuja, en orden:

1. Fondo y resaltado de línea(s) con selección / línea actual.
2. Rects de selección (desde offsets → posiciones vía render model).
3. Gutter: números de línea, indicadores de fold (`▸`/`▾` como path propio, no emoji ni fuente de iconos).
4. Runs de texto con `drawText` usando layouts cacheados por run (§7).
5. Indicador de líneas ocultas en líneas colapsadas (`⋯ N líneas` como run sintético del modelo, no del documento).
6. Scrollbars (propias, finas, auto-ocultables) si el host no aporta las suyas.

Reglas:

- **Nada de un composable por línea ni por run.** Un Canvas, dibujo imperativo: es la única forma de sostener 60 fps con miles de líneas y de que Android gama baja (Galaxy A05) no sufra.
- Redibujo acotado: cambios de selección/scroll invalidan el Canvas, no recomponen el árbol. El estado de scroll vive en un holder leído en la fase de draw cuando sea posible.
- Gestos: tap para posicionar, drag para seleccionar, doble tap palabra, triple tap línea, long-press en Android para selección + handle básico, rueda/trackpad en desktop, pinch/`Ctrl+rueda` para zoom con clamp (p. ej. 9–28 sp) y ancla en el punto del gesto.
- Teclado (desktop y Android con teclado físico): flechas mueven el extremo activo de la selección, `Shift+flechas` extiende, `Home/End`, `PageUp/PageDown`, `Ctrl/Cmd+A/C`. Sin edición: cualquier tecla de carácter se ignora.
- Copiar: `LocalClipboardManager` por defecto; `onCopy` permite al host interceptar (p. ej. Lutter puede registrar o transformar). Copiar sin selección = no-op, nunca copia la línea entera en silencio.

### 6.1 Hit-testing y selección

- `y → línea visible → lineIndex real` con `lineHeightPx` y scroll; `x → run` por búsqueda binaria; dentro del run, offset por medición de prefijos cacheada por el measurer.
- Tabs: expansión a tab stops configurables (default 4) en el measurer, no reemplazando el texto; el offset sigue refiriendo al documento original.
- Caracteres anchos (CJK, emoji): el ancho sale del measurer real, no de `column * charWidth`. La suposición monoespaciada es optimización con verificación, no contrato.

---

## 7. Text measurer

```kotlin
public interface EditorTextMeasurer {
    public fun measure(text: String, style: RunStyle): MeasuredRun   // ancho + avances por carácter si hace falta
    public val lineHeightPx: Float
    public val spaceWidthPx: Float
}
```

- Implementación Compose: envuelve `TextMeasurer` de Compose (`rememberTextMeasurer`) con cache LRU por `(texto, estilo, fontSize, density)`. Los `TextLayoutResult` se reutilizan entre layout y draw: medir dos veces es el error clásico.
- El motor (nativo o Kotlin) **no mide con fuentes del sistema por su cuenta**: pide mediciones a través de esta interfaz o recibe anchos ya calculados. Si el core nativo trae su propio sistema de medición, se usa solo como estimación interna y el render model final se corrige con el measurer de Compose; la fuente de verdad visual es Compose, porque es quien dibuja.
- Invalidación: cambio de fuente/tamaño/density ⇒ cache nueva y re-layout del viewport, no del documento.
- En tests: measurer fake determinista (ancho fijo por carácter) para goldens estables sin fuentes reales.

---

## 8. Bindings JNI sobre la C API MIT

### 8.1 Verificación previa (bloqueante antes de codificar)

Antes de escribir una línea de JNI, fijar el core por **commit exacto** y leer su header público para confirmar, con evidencia en el repo:

- [ ] Licencia MIT del core y texto exacto a atribuir.
- [ ] Superficie C pública: creación/destrucción de documento o sesión, carga de texto, consulta de líneas/spans/folds/layout, liberación de memoria (quién es dueño de cada puntero devuelto).
- [ ] Thread-safety declarada o ausencia de ella.
- [ ] Codificación esperada (UTF-8 asumido; confirmar) y manejo de errores (códigos vs. null).
- [ ] Sistema de build del core (CMake asumido) y targets que compila sin parches.

Si la C API no expone layout/spans reutilizables, el nativo se usa para lo que sí exponga (p. ej. parseo/folds) y el resto lo hace Kotlin: la interfaz `EditorEngine` absorbe esa diferencia y la API pública no cambia. **No** se parchea el core en v1; si hiciera falta un parche, va como fork documentado con su licencia, decisión separada.

### 8.2 Forma del binding

```
Kotlin (native)                C++ (shim propio, Apache-2.0)        Core MIT
NativeEditorEngine  ──JNI──►   sweeteditor_jni.cpp        ──C API──►  libcore
  (internal JNI decls)          convierte tipos, dueños, errores     (sin modificar)
```

- Shim C++ propio y mínimo: convierte `jstring`/arrays, valida handles, traduce códigos de error a excepciones Kotlin tipadas internas, y garantiza liberación en todos los caminos.
- Handle nativo como `Long` opaco en Kotlin, envuelto en una clase con `close()` idempotente y `Cleaner`/finalización solo como red de seguridad, nunca como mecanismo principal.
- Sin callbacks nativo→Kotlin en v1 salvo, si hiciera falta, medición de texto; y en ese caso, callback síncrono en el mismo hilo, documentado. Preferencia: pasar anchos ya medidos y evitar el callback.

### 8.3 Frontera de datos

- Texto: Kotlin `String` (UTF-16) → UTF-8 en el shim (`GetStringUTFChars` no sirve para todo Unicode: usar conversión explícita desde `jchar` o pasar `ByteArray` UTF-8 construido en Kotlin). Los offsets que cruzan la frontera se convierten con una tabla de mapeo por documento o por línea; **ningún offset UTF-8 llega a la API pública**.
- Resultados (spans/folds/líneas): arrays primitivos empaquetados (`IntArray` con stride fijo documentado) en vez de objetos por elemento: menos asignaciones, parsing trivial, testeable.
- Memoria devuelta por el core: se copia a memoria JVM y se libera según el contrato del header, en el shim, siempre. Nada de punteros retenidos entre llamadas salvo el handle de sesión.

### 8.4 Carga de librerías

| Plataforma | Empaquetado | Carga |
|---|---|---|
| Android | `.so` por ABI en el AAR (`arm64-v8a`, `armeabi-v7a`, `x86_64` para emulador) | `System.loadLibrary` estándar |
| Desktop JVM | Nativos por OS/arch dentro del jar (`natives/linux-x86_64/…`, `windows-x86_64/…`, `macos-arm64/…`, `macos-x86_64/…`) | Extracción a directorio temporal/cache + `System.load`, con verificación de hash opcional |

- `RegisterNatives` en `JNI_OnLoad`: el binding no depende de nombres de paquete/clase, sobrevive a R8/ProGuard del consumidor. Aun así se publican reglas consumer de ProGuard mínimas.
- Fallo de carga (ABI no soportada, archivo ausente, `UnsatisfiedLinkError`, versión incompatible): se captura, se registra diagnóstico y se cae al motor Kotlin (§9). **Nunca** se propaga como crash al abrir un archivo.
- Diagnóstico público mínimo:

```kotlin
public object SweetEditorNative {
    public fun isAvailable(): Boolean
    public fun diagnostics(): NativeDiagnostics // cargado, plataforma, motivo si no
    public fun createEngine(): EditorEngine     // nativo si puede, Kotlin si no
}
```

El host decide: `createEngine()` para “lo mejor disponible”, o `KotlinEditorEngine()` para determinismo total. Lutter/anything-preview no deberían necesitar saber cuál corre, salvo para reportar bugs.

### 8.5 Hilos

- El handle nativo se usa desde un único hilo confinado por estado (dispatcher propio o el del host serializado con `Mutex`). Si el header garantiza thread-safety, se documenta y se relaja; si no, confinamiento es el default.
- Layout/highlight fuera del hilo de UI; el `RenderModel` resultante se publica como snapshot inmutable. Cancelación por versión de documento: resultados viejos se descartan, no se pintan.

---

## 9. ~~Fallback pure-Kotlin~~ (eliminado 2027-01-01; ver banner inicial)

`KotlinEditorEngine` implementa el mismo `EditorEngine` sin nativo:

- Índice de líneas, folds por provider o por heurística de llaves/indentación, spans por `SyntaxProvider`, layout por viewport con el measurer.
- Es el motor de: plataformas sin nativo, fallo de carga, tests, previews de Compose, y cualquier host que prefiera cero binarios.
- **Paridad funcional obligatoria:** toda feature v1 funciona en Kotlin. El nativo aporta velocidad en archivos grandes, no features exclusivas. Si una feature solo puede ir en nativo, no entra en v1.
- Rendimiento objetivo del fallback: fluido con archivos típicos de código (miles de líneas) gracias a layout por viewport; degradación aceptable y medida en archivos enormes, nunca bloqueo de UI (trabajo en background, publicación incremental del modelo).

Esta paridad es también la estrategia legal/práctica: la librería es útil y publicable aunque el binario nativo no esté, y ningún consumidor queda rehén de un `.so`.

---

## 10. Autocomplete: arquitectura definida, apagada en v1

```kotlin
public fun interface CompletionProvider {
    public suspend fun completions(request: CompletionRequest): List<CompletionItem>
}
public data class CompletionRequest(
    public val document: EditorDocument,
    public val offset: Int,
    public val trigger: CompletionTrigger,
)
public enum class CompletionTrigger { Manual, Typing, Dot }
public data class CompletionItem(
    public val label: String,
    public val insertText: String,
    public val detail: String? = null,
    public val kind: CompletionKind = CompletionKind.Text,
)
public enum class CompletionKind { Text, Keyword, Function, Class, Property, Snippet }
```

Reglas v1:

- El tipo existe en `core.provider` para que Lutter/anything-preview puedan diseñar contra él.
- `SweetEditorState` acepta `completionProvider: CompletionProvider? = null` y `completionsEnabled: Boolean = false`.
- Con `false` (único valor soportado en v1): el provider **nunca se invoca**, no hay UI de popup, no hay atajos activos. Pasar `true` en v1 es error de programación documentado (se ignora con diagnóstico, no se finge que funciona).
- Sin edición no hay inserción posible: activar autocomplete exige v2 editable. Definir la arquitectura ahora evita rediseñar la API después; fingirla activa sería deuda y engaño al consumidor.

---

## 11. Tabs-per-file: integración con Lutter y anything-preview

La librería **no** trae widget de tabs. Trae el estado por archivo que hace que las tabs del host funcionen bien:

```kotlin
// Patrón del host (Lutter / anything-preview), no código de la librería:
class OpenFile(
    val id: String,                 // ruta o id propio del host
    val state: SweetEditorState,    // scroll, selección, folds viven acá
)
```

Contrato de integración:

- Un `SweetEditorState` por archivo abierto; cambiar de tab = cambiar qué estado se pasa a `SweetEditorView`. Scroll/selección/folds se conservan porque viven en el estado, no en el composable.
- Cerrar tab ⇒ `state.close()` (libera nativo). Reabrir ⇒ estado nuevo.
- El host es dueño de: lista de tabs, orden, títulos, iconos, dirty/read-only badges, persistencia de sesión. La librería no conoce rutas ni proyecto.
- Restauración de sesión (opcional, v1.1): serializar `{scrollLine, selection, collapsedFolds, fontSize}` por archivo a un DTO propio del host; la librería ofrece `snapshotViewState()` / `restoreViewState(...)` con tipos simples, sin imponer formato de persistencia.
- Memoria: estados de tabs no visibles no retienen render models grandes; solo documento + vista. El modelo se recalcula al volver a la tab.
- anything-preview: mismo patrón con documentos generados (XML/Compose/HTML-CSS) y su `languageId`; el highlighter puede ser el suyo vía `SyntaxProvider`, sin depender de `sweeteditor-highlight`.

Ejemplo mínimo de uso (host):

```kotlin
val state = remember(fileId) {
    SweetEditorState(
        initialDocument = EditorDocument.of(text, languageId = "kotlin"),
        syntaxProvider = KotlinSyntaxProvider,
        foldProvider = BraceFoldProvider,
        engine = SweetEditorNative.createEngine(), // nativo o fallback, transparente
    )
}
DisposableEffect(state) { onDispose { state.close() } }
SweetEditorView(state = state, theme = if (dark) SweetEditorTheme.Dark else SweetEditorTheme.Light)
```

---

## 12. Testing

| Capa | Qué se prueba | Cómo |
|---|---|---|
| Core | Índice de líneas, offsets, selección, folds visibles/ocultos, reemplazo de documento | Unit tests common, sin Compose |
| Render model | Runs, posiciones, hit-testing inverso, líneas colapsadas | Measurer fake determinista + goldens de texto |
| Paridad de motores | Mismo documento ⇒ mismo modelo (o diferencias documentadas) en Kotlin vs. nativo | Test parametrizado; nativo solo donde CI tenga binario |
| Compose | Dibujo, gestos de selección, copiar, zoom, gutter/fold tap | Compose UI test + screenshot tests (Roborazzi/Paparazzi según lo que ya use el repo) |
| JNI | Carga, fallo de carga → fallback, conversión UTF-8/UTF-16 con emoji/CJK, `close()` doble, uso tras `close()` | Tests JVM/Android instrumentados acotados |
| Providers | Highlighters built-in sobre corpus chico y representativo | Goldens de spans |

Reglas: ningún test nuevo diferido/`@Ignore` para cerrar v1; los goldens se revisan como código; un bug de paridad nativo↔Kotlin es bug de v1, no “diferencia aceptable” sin documentar.

---

## 13. Build y CI

- Kotlin Multiplatform con targets `android` y `jvm`; Compose Multiplatform alineado a la versión que ya usen Lutter/anything-preview (no imponer upgrade a los consumidores).
- `explicitApi()` en módulos publicados; ABI dump (binary-compatibility-validator) revisado en cada PR que toque API pública.
- Nativo: CMake + NDK para Android; compilación desktop por OS en CI (Linux/Windows/macOS) con la matriz mínima que se vaya a publicar. Sin binario para una plataforma ⇒ esa plataforma usa fallback y se declara así, no se promete soporte nativo.
- CI: tests common + JVM, lint/format según convención de los repos de Jessica, build de sample Android y desktop, verificación de que `core` no arrastra Compose/JNI.
- Versionado semántico; hasta 1.0, cambios de API permitidos pero anotados en changelog. Nada de publicar snapshots como si fueran releases.

---

## 14. Publicación (después, gratis; no ahora)

Orden pensado para costo cero y fricción mínima:

1. **GitHub Packages** (Maven) desde el repo propio: gratis para repos públicos, integrado con Actions, ideal para que Lutter/anything-preview consuman versiones reales antes de la exposición pública total. Limitación conocida: consumir desde GitHub Packages suele requerir autenticación incluso en paquetes públicos, lo que fricciona a terceros.
2. **Maven Central** vía Sonatype Central Portal: gratis, sin autenticación para consumir, es el destino final para una librería Kotlin pública. Requiere namespace verificado (`io.github.rotalexdev` se verifica con el control de la cuenta de GitHub), firma GPG y metadatos completos (POM, fuentes, javadoc).
3. Coordinadas estables desde el día uno para no romper consumidores al migrar de registro:

```kotlin
implementation("io.github.rotalexdev:sweeteditor-compose:<version>")
implementation("io.github.rotalexdev:sweeteditor-native:<version>")   // opcional
implementation("io.github.rotalexdev:sweeteditor-highlight:<version>") // opcional
```

- `sweeteditor-compose` arrastra `core`; `native` y `highlight` son opt-in.
- Cada release: tag, changelog, artefactos firmados donde el registro lo pida, y nota explícita de qué plataformas traen binario nativo y cuáles van con fallback.
- **Esta etapa no publica nada**: ni paquetes, ni releases, ni anuncio. Primero código + tests + sample funcionando en Lutter o anything-preview.

---

## 15. Licencias y procedencia

- Wrapper, shim JNI, renderer, providers built-in y sample: **Apache-2.0**, copyright de Jessica/rotalexdev, `LICENSE` + `NOTICE` en el repo y en cada artefacto.
- Core nativo: **MIT** de su autor; se incluye su texto de licencia y atribución en `NOTICE` y en la documentación del artefacto `sweeteditor-native`. No se relicencia código ajeno como propio.
- **lumkit: no se usa.** Ni código, ni API, ni artefactos `io.github.lumkit:*`. Si en el futuro se evaluara usar su artefacto publicado como dependencia en vez de este wrapper, sería una decisión distinta y explícita, no una mezcla silenciosa.
- Dependencias de runtime auditadas por licencia antes de publicar (Compose/coroutines: Apache-2.0). Sin dependencias GPL en el camino de la librería.

---

## 16. Riesgos y decisiones abiertas

| Riesgo / duda | Impacto | Mitigación en este diseño |
|---|---|---|
| La C API MIT no expone lo que se asume (layout/spans) | El nativo aporta menos | `EditorEngine` absorbe; fallback completo; verificación §8.1 antes de codificar |
| Medición de texto nativa ≠ Compose | Texto corrido, selección desalineada | Compose es fuente de verdad visual (§7) |
| Offsets UTF-8 vs UTF-16 | Selección rota con emoji/CJK | Conversión solo en la frontera JNI, tests dedicados |
| Binarios desktop por OS/arch | Matriz CI y tamaño de artefacto | Fallback declarado por plataforma; publicar solo lo compilado en CI |
| Archivos enormes | Layout/highlight costosos | Viewport + background + cancelación por versión |
| R8/ProGuard del consumidor | JNI roto en release | `RegisterNatives` + reglas consumer + test con minificación en sample |
| Alcance: “ya que estamos, editable” | v1 no cierra nunca | Read-only es el contrato v1; edición es v2 con su diseño |

Decisiones que quedan para Jessica antes de implementar:

1. Nombre final del repo/artefactos (`sweeteditor-*` propuesto; verificar disponibilidad en Maven Central y que no colisione con marcas del core).
2. ¿`softWrap` entra en v1 o espera demanda real de Lutter/anything-preview?
3. Plataformas desktop con nativo en la primera release vs. fallback declarado.
4. ¿Highlighters built-in mínimos (Kotlin/XML/JSON) o solo interfaz y que cada host traiga el suyo?

---

## 17. Roadmap por fases

| Fase | Entregable | Cierre |
|---|---|---|
| 0 | Verificación §8.1 contra el header del core fijado por commit; nota de evidencia en el repo | Checklist completa o alcance nativo reducido por escrito |
| 1 | `core` + motor Kotlin + render model + tests | Goldens verdes sin Compose ni nativo |
| 2 | `compose`: Canvas, selección, copiar, folding, gutter, zoom | Sample desktop+Android usable; screenshot tests |
| 3 | Integración tabs-per-file en un consumidor real (Lutter o anything-preview) | Una tab por archivo con estado retenido, en uso real |
| 4 | `native`: shim JNI Android + desktop, fallback probado, paridad | Tests de paridad y de fallo de carga verdes |
| 5 | `highlight` built-ins + accesibilidad + docs de uso | Corpus de spans y semantics verificados |
| 6 | Publicación GitHub Packages → Maven Central | Recién con aprobación explícita; nada antes |

Autocomplete y edición quedan para una v2 diseñada sobre la API de providers ya definida, no como parche sobre v1.
