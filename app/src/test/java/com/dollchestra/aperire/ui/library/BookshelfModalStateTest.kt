package com.dollchestra.aperire.ui.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfModalStateTest {

    private fun testBook(id: Long, title: String = "Book $id") = Book(
        id = id,
        title = title,
        totalChapters = 3,
        source = BookSource(
            bookId = id,
            localFileUri = "/sandbox/book_$id.txt",
            fileSize = 1024L,
            format = "txt",
            charset = "UTF-8"
        )
    )

    @Test
    fun modalSnapshot_nonEmptyInvariantsEnforced() {
        assertThrows(IllegalArgumentException::class.java) {
            BookshelfModal.CategoryAssignment(emptySet())
        }
        assertThrows(IllegalArgumentException::class.java) {
            BookshelfModal.DeleteConfirm(emptySet())
        }
        assertThrows(IllegalArgumentException::class.java) {
            BookshelfModal.AddCategoryDialog(emptySet())
        }
    }

    @Test
    fun categoryAssignmentAndDeleteConfirm_snapshotIdsAndNeverResurrectAfterClearAndReselect() {
        val validIds = setOf(1L, 2L, 3L, 4L)
        var state = BookshelfInteractionState()
            .toggleBookSelection(1L)
            .toggleBookSelection(2L)
            .openCategoryAssignment(validIds)

        assertEquals(BookshelfModal.CategoryAssignment(setOf(1L, 2L)), state.activeModal)

        state = state.clearSelection()
        assertFalse(state.isInSelectionMode)
        assertEquals(BookshelfModal.None, state.activeModal)

        state = state.toggleBookSelection(3L)
        assertEquals(setOf(3L), state.selectedBookIds)
        assertEquals(BookshelfModal.None, state.activeModal)

        state = state.openDeleteConfirm(validIds)
        assertEquals(BookshelfModal.DeleteConfirm(setOf(3L)), state.activeModal)

        state = state.toggleBookSelection(3L)
        assertTrue(state.selectedBookIds.isEmpty())
        assertEquals(BookshelfModal.None, state.activeModal)

        state = state.toggleBookSelection(4L)
        assertEquals(setOf(4L), state.selectedBookIds)
        assertEquals(BookshelfModal.None, state.activeModal)
    }

    @Test
    fun completeModalAction_clearsSelectionAndModalAtomically() {
        val state = BookshelfInteractionState()
            .toggleBookSelection(10L)
            .openDeleteConfirm(setOf(10L, 20L))
            .completeModalAction()

        assertEquals(emptySet<Long>(), state.selectedBookIds)
        assertEquals(BookshelfModal.None, state.activeModal)
    }

    @Test
    fun viewOptionsBottomSheetAndAddCategoryDialog_areMutuallyExclusive() {
        var state = BookshelfInteractionState().openViewOptionsBottomSheet()
        assertEquals(BookshelfModal.ViewOptionsBottomSheet, state.activeModal)

        state = state.openAddCategoryDialog()
        assertEquals(BookshelfModal.AddCategoryDialog(returnToSelectionIds = null), state.activeModal)

        state = state.openViewOptionsBottomSheet()
        assertEquals(BookshelfModal.ViewOptionsBottomSheet, state.activeModal)

        state = state.toggleBookSelection(1L)
        assertEquals(setOf(1L), state.selectedBookIds)
        assertEquals(BookshelfModal.None, state.activeModal)

        val blockedSort = state.openViewOptionsBottomSheet()
        assertEquals(BookshelfModal.None, blockedSort.activeModal)
    }

    @Test
    fun addCategoryFromAssignment_restoresCategoryAssignmentOnlyWhenValid() {
        val validIds = setOf(1L, 2L, 3L)
        val openedFromAssignment = BookshelfInteractionState()
            .toggleBookSelection(1L)
            .toggleBookSelection(2L)
            .openCategoryAssignment(validIds)
            .openAddCategoryFromAssignment()

        assertEquals(
            BookshelfModal.AddCategoryDialog(returnToSelectionIds = setOf(1L, 2L)),
            openedFromAssignment.activeModal
        )

        val restoredAll = openedFromAssignment.dismissModal(validIds)
        assertEquals(BookshelfModal.CategoryAssignment(setOf(1L, 2L)), restoredAll.activeModal)

        val partiallyPruned = openedFromAssignment.reconcile(setOf(2L, 3L))
        assertEquals(setOf(2L), partiallyPruned.selectedBookIds)
        assertEquals(
            BookshelfModal.AddCategoryDialog(returnToSelectionIds = setOf(2L)),
            partiallyPruned.activeModal
        )
        assertEquals(
            BookshelfModal.CategoryAssignment(setOf(2L)),
            partiallyPruned.dismissModal(setOf(2L, 3L)).activeModal
        )

        val allInvalid = openedFromAssignment.reconcile(setOf(99L))
        assertTrue(allInvalid.selectedBookIds.isEmpty())
        assertEquals(BookshelfModal.None, allInvalid.activeModal)
    }

    @Test
    fun externalBookDeletionOrFilterChange_prunesSelectionAndDismissesStaleModals() {
        val initial = BookshelfInteractionState()
            .toggleBookSelection(1L)
            .toggleBookSelection(2L)
            .openDeleteConfirm(setOf(1L, 2L, 3L))

        val afterSingleBookRemoved = initial.reconcile(setOf(2L, 3L))
        assertEquals(setOf(2L), afterSingleBookRemoved.selectedBookIds)
        assertEquals(BookshelfModal.DeleteConfirm(setOf(2L)), afterSingleBookRemoved.activeModal)

        val afterAllSelectedRemoved = afterSingleBookRemoved.reconcile(setOf(3L))
        assertTrue(afterAllSelectedRemoved.selectedBookIds.isEmpty())
        assertEquals(BookshelfModal.None, afterAllSelectedRemoved.activeModal)

        val afterReselect = afterAllSelectedRemoved.toggleBookSelection(3L)
        assertEquals(setOf(3L), afterReselect.selectedBookIds)
        assertEquals(BookshelfModal.None, afterReselect.activeModal)
    }

    @Test
    fun reconcile_preservesDockAddCategoryAndSortSheetWhenBooksChange() {
        val sortState = BookshelfInteractionState().openViewOptionsBottomSheet()
        assertEquals(BookshelfModal.ViewOptionsBottomSheet, sortState.reconcile(emptySet()).activeModal)

        val addCategoryState = BookshelfInteractionState().openAddCategoryDialog()
        assertEquals(
            BookshelfModal.AddCategoryDialog(returnToSelectionIds = null),
            addCategoryState.reconcile(emptySet()).activeModal
        )
    }

    @Test
    fun groupSelectionAndSelectAll_reconcileCleanlyWithActiveGroupChanges() {
        val groupBooks = listOf(testBook(1L), testBook(2L))
        val group = BookGroup(type = BookshelfGroupBy.Author, name = "Author A", books = groupBooks)

        var state = BookshelfInteractionState().toggleGroupSelection(group)
        assertEquals(setOf(1L, 2L), state.selectedBookIds)

        state = state.toggleGroupSelection(group)
        assertTrue(state.selectedBookIds.isEmpty())

        state = state.toggleSelectAll(groupBooks)
        assertEquals(setOf(1L, 2L), state.selectedBookIds)

        state = state.toggleSelectAll(groupBooks)
        assertTrue(state.selectedBookIds.isEmpty())

        val prunedAfterGroupExit = BookshelfInteractionState()
            .toggleSelectAll(groupBooks)
            .reconcile(validBookIds = setOf(2L, 3L))
        assertEquals(setOf(2L), prunedAfterGroupExit.selectedBookIds)
    }

    @Test
    fun deselectAllAfterSelectAll_restoresPreSelectAllSelectionAndStaysInSelectionMode() {
        val books = listOf(testBook(1L), testBook(2L), testBook(3L))

        var state = BookshelfInteractionState()
            .toggleBookSelection(1L)
            .toggleSelectAll(books)
        assertEquals(setOf(1L, 2L, 3L), state.selectedBookIds)

        state = state.toggleSelectAll(books)
        assertEquals(setOf(1L), state.selectedBookIds)
        assertTrue(state.isInSelectionMode)

        state = state.toggleSelectAll(books).toggleSelectAll(books)
        assertEquals(setOf(1L), state.selectedBookIds)

        val restoredAfterModalDismiss = BookshelfInteractionState()
            .toggleBookSelection(1L)
            .toggleBookSelection(2L)
            .toggleSelectAll(books)
            .openCategoryAssignment(setOf(1L, 2L, 3L))
            .dismissModal(setOf(1L, 2L, 3L))
            .toggleSelectAll(books)
        assertEquals(setOf(1L, 2L), restoredAfterModalDismiss.selectedBookIds)
        assertTrue(restoredAfterModalDismiss.isInSelectionMode)

        val afterManualEditThenSelectAll = BookshelfInteractionState()
            .toggleBookSelection(1L)
            .toggleSelectAll(books)
            .toggleBookSelection(2L)
            .toggleSelectAll(books)
            .toggleSelectAll(books)
        assertEquals(setOf(1L, 3L), afterManualEditThenSelectAll.selectedBookIds)

        val afterOriginalDeleted = BookshelfInteractionState()
            .toggleBookSelection(1L)
            .toggleSelectAll(books)
            .reconcile(setOf(2L, 3L))
            .toggleSelectAll(listOf(testBook(2L), testBook(3L)))
        assertTrue(afterOriginalDeleted.selectedBookIds.isEmpty())
        assertFalse(afterOriginalDeleted.isInSelectionMode)
    }

    @Test
    fun emptyCategoryGuidanceModals_surviveEmptyReconcileAndCloseWhenSelectionStarts() {
        val editState = BookshelfInteractionState().openEditCategoryDialog(categoryId = 7L)
        assertEquals(BookshelfModal.EditCategoryDialog(7L), editState.reconcile(emptySet()).activeModal)
        assertEquals(BookshelfModal.None, editState.toggleBookSelection(1L).activeModal)

        val pickState = BookshelfInteractionState().openPickBooksForCategory(categoryId = 7L)
        assertEquals(BookshelfModal.PickBooksForCategory(7L), pickState.reconcile(emptySet()).activeModal)
        assertEquals(BookshelfModal.None, pickState.toggleBookSelection(1L).activeModal)
    }
}
