package io.github.rotalexdev.sweeteditor.core

/**
 * Category of a [DocumentSymbol]. Host-side only, like [TokenKind]:
 * symbols never cross the wire to the compiled core, they drive
 * outline panels, breadcrumbs and sticky scroll in the host UI.
 */
public enum class SymbolKind {
    MODULE, NAMESPACE, CLASS, INTERFACE, STRUCT, ENUM, OBJECT, TRAIT,
    FUNCTION, METHOD, CONSTRUCTOR, PROPERTY, FIELD, VARIABLE, CONSTANT,
    TYPE, HEADING, KEY, SECTION, TAG, SELECTOR, TABLE,
}

/**
 * One named declaration in a document: a class, function, heading,
 * key, tag... [line]/[column] point at the declaration name (0-based,
 * UTF-16 columns like everywhere else), [endLine] is the last line
 * of its body (equal to [line] for leaf declarations such as a
 * property), [detail] carries the qualifier a panel shows after the
 * name (receiver type, heading level, tag id...), and [children] are
 * the declarations nested directly inside this one, in document
 * order. Immutable, like every host snapshot type.
 */
public data class DocumentSymbol(
    /** Declaration name as written, e.g. `SweetEditorView`. */
    public val name: String,
    /** What sort of declaration this is. */
    public val kind: SymbolKind,
    /** 0-based line of the declaration name. */
    public val line: Int,
    /** 0-based UTF-16 column of the declaration name. */
    public val column: Int,
    /** Last 0-based line of the body; [line] itself for leaves. */
    public val endLine: Int = line,
    /** Qualifier shown after the name, or null. */
    public val detail: String? = null,
    /** Declarations nested directly inside, in document order. */
    public val children: List<DocumentSymbol> = emptyList(),
) {
    /** True when [targetLine] lies inside this symbol's body. */
    public fun contains(targetLine: Int): Boolean = targetLine in line..endLine
}

/**
 * Host outline input: the document's symbol tree, recomputed per
 * snapshot like the other providers. Why a provider: only the host's
 * parser/lexer knows what a declaration is in the document's
 * language, so outline, folding and highlighting agree by
 * construction when they share one.
 */
public fun interface OutlineProvider {
    /** Symbol tree for [doc], roots in document order. */
    public fun symbols(doc: EditorDocument): List<DocumentSymbol>
}

/** This symbol and all descendants, depth-first in document order. */
public fun DocumentSymbol.flatten(): List<DocumentSymbol> =
    listOf(this) + children.flatMap { it.flatten() }

/** Every symbol in the tree, depth-first in document order. */
public fun List<DocumentSymbol>.flattenOutline(): List<DocumentSymbol> =
    flatMap { it.flatten() }

/**
 * The chain of symbols enclosing [targetLine], outermost first: the
 * breadcrumb path. A symbol encloses a line when the line is inside
 * its body; siblings never both enclose, so the chain is unique.
 */
public fun List<DocumentSymbol>.enclosingSymbols(targetLine: Int): List<DocumentSymbol> {
    val chain = mutableListOf<DocumentSymbol>()
    var level = this
    while (true) {
        val hit = level.firstOrNull { it.contains(targetLine) } ?: break
        chain += hit
        level = hit.children
    }
    return chain
}

/**
 * Sticky-scroll rows for a viewport whose first visible line is
 * [firstVisibleLine]: the enclosing chain of that line, minus any
 * symbol whose own declaration line is already visible (it needs no
 * sticky copy), capped to the [maxCount] deepest rows so the sticky
 * header never eats the viewport. Empty at the document top.
 */
public fun List<DocumentSymbol>.stickySymbols(
    firstVisibleLine: Int,
    maxCount: Int = 5,
): List<DocumentSymbol> {
    if (maxCount <= 0 || firstVisibleLine <= 0) return emptyList()
    return enclosingSymbols(firstVisibleLine)
        .filter { it.line < firstVisibleLine }
        .takeLast(maxCount)
}
