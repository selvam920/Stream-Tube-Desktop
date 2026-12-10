package com.streamtube.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/**
 * GitHub release notes as text, not Markdown source: headings, bullets, **bold**, `code`, *italic* and
 * links (their text). Tables and the "(#123; thanks @someone)" credits are left out: they mean nothing here.
 */
@Composable
fun ReleaseNotes(markdown: String, modifier: Modifier = Modifier) {
    val blocks = remember(markdown) { parseNotes(markdown) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier) {
        blocks.forEachIndexed { i, b ->
            when (b) {
                is NoteBlock.Heading -> {
                    if (i > 0) Spacer(Modifier.height(10.dp))
                    Text(b.text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                }
                is NoteBlock.Bullet -> Row(Modifier.padding(vertical = 2.dp)) {
                    Text("•", style = MaterialTheme.typography.bodySmall, color = muted)
                    Spacer(Modifier.width(8.dp))
                    Text(b.text, style = MaterialTheme.typography.bodySmall, color = muted)
                }
                is NoteBlock.Paragraph -> Text(b.text, style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(vertical = 2.dp))
                NoteBlock.Gap -> Spacer(Modifier.height(6.dp))
            }
        }
    }
}

internal sealed interface NoteBlock {
    data class Heading(val text: String) : NoteBlock
    data class Bullet(val text: AnnotatedString) : NoteBlock
    data class Paragraph(val text: AnnotatedString) : NoteBlock
    data object Gap : NoteBlock
}

private val CREDITS = Regex("""\s*\((?:#\d+|thanks)[^)]*\)""", RegexOption.IGNORE_CASE)
private val INLINE = Regex("""\*\*(.+?)\*\*|`([^`]+)`|\[([^\]]+)]\([^)]*\)|(?<![\w*])\*([^*\s][^*]*)\*""")

internal fun parseNotes(markdown: String): List<NoteBlock> {
    val out = mutableListOf<NoteBlock>()
    for (raw in markdown.replace("\r", "").lines()) {
        val line = CREDITS.replace(raw, "").trimEnd()
        val t = line.trim()
        when {
            t.isEmpty() -> if (out.isNotEmpty() && out.last() != NoteBlock.Gap) out += NoteBlock.Gap
            t.startsWith("|") || t.matches(Regex("-{3,}")) -> Unit
            t.startsWith("#") -> out += NoteBlock.Heading(plain(t.trimStart('#').trim()))
            t.startsWith("- ") || t.startsWith("* ") -> out += NoteBlock.Bullet(inline(t.drop(2).trim()))
            else -> out += NoteBlock.Paragraph(inline(t))
        }
    }
    while (out.lastOrNull() == NoteBlock.Gap) out.removeAt(out.lastIndex)
    // A heading right after a gap needs no gap: the heading adds its own space.
    return out.filterIndexed { i, b -> !(b == NoteBlock.Gap && out.getOrNull(i + 1) is NoteBlock.Heading) }
}

private fun plain(s: String): String = inline(s).text

private fun inline(s: String): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (m in INLINE.findAll(s)) {
        append(s.substring(at, m.range.first))
        val (bold, code, link, italic) = m.destructured
        when {
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
            code.isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code) }
            link.isNotEmpty() -> append(link)
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic) }
        }
        at = m.range.last + 1
    }
    append(s.substring(at))
}
