package ch.cluf.vinarium.core

/** A block in a vertical flow layout, with its height and page-break hint. */
data class FlowBlock<T>(
    val value: T,
    val height: Float,
    /** When true, the block must stay on the same page as the next block. */
    val keepWithNext: Boolean = false,
)

/**
 * Pure vertical pagination. Blocks are laid out top to bottom; a block marked
 * [FlowBlock.keepWithNext] is moved to the next page together with the chain
 * of blocks that must follow it (for example a producer header with its first
 * wine and row), so no heading is left alone at the bottom of a page.
 */
object PdfPagination {
    private const val EPSILON = 0.01f

    fun <T> paginate(
        blocks: List<FlowBlock<T>>,
        firstPageHeight: Float,
        nextPageHeight: Float,
    ): List<List<FlowBlock<T>>> {
        require(firstPageHeight > 0f) { "firstPageHeight must be positive" }
        require(nextPageHeight > 0f) { "nextPageHeight must be positive" }
        if (blocks.isEmpty()) return emptyList()

        val pages = mutableListOf<MutableList<FlowBlock<T>>>().apply { add(mutableListOf()) }
        var pageHeight = firstPageHeight
        var used = 0f
        var index = 0
        while (index < blocks.size) {
            val required = chainHeight(blocks, index)
            if (used > 0f && used + required > pageHeight + EPSILON) {
                pages += mutableListOf<FlowBlock<T>>()
                pageHeight = nextPageHeight
                used = 0f
            }
            val block = blocks[index]
            pages.last() += block
            used += block.height
            index++
        }
        return pages
    }

    private fun <T> chainHeight(blocks: List<FlowBlock<T>>, start: Int): Float {
        var height = 0f
        var index = start
        while (index < blocks.size) {
            height += blocks[index].height
            if (!blocks[index].keepWithNext) break
            index++
        }
        return height
    }
}
