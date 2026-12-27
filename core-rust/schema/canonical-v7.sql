-- Aperire Canonical SQLite Schema (v7)
-- Source of Truth: core/data/schemas/com.dollchestra.aperire.data.db.AppDatabase/7.json
-- Room identityHash (Android reference only): c802d5c9d18699ea555e8de9d31377cd
--
-- Used across all native platform persistence layers:
--   * Android: Room (Jetpack)
--   * iOS / iPadOS / macOS: GRDB.swift
--   * Windows (WinUI 3): Microsoft.Data.Sqlite / EF Core
--
-- All platforms MUST enable WAL journal mode and foreign key enforcement on connection open.

PRAGMA foreign_keys = ON;
PRAGMA user_version = 7;

CREATE TABLE IF NOT EXISTS `books` (
    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    `bookUuid` TEXT NOT NULL,
    `shelfState` TEXT NOT NULL,
    `shelfStateUpdatedAt` INTEGER NOT NULL,
    `title` TEXT NOT NULL,
    `author` TEXT,
    `description` TEXT,
    `series` TEXT,
    `seriesPosition` REAL,
    `coverPath` TEXT,
    `coverHash` TEXT,
    `coverUpdatedAt` INTEGER NOT NULL,
    `coverProbeState` TEXT NOT NULL,
    `wordCount` INTEGER NOT NULL,
    `totalChapters` INTEGER NOT NULL,
    `metadataJson` TEXT,
    `metadataUpdatedAt` INTEGER NOT NULL,
    `createdAt` INTEGER NOT NULL,
    `lastReadAt` INTEGER NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS `index_books_bookUuid` ON `books` (`bookUuid`);
CREATE INDEX IF NOT EXISTS `index_books_shelfState_lastReadAt` ON `books` (`shelfState`, `lastReadAt`);
CREATE INDEX IF NOT EXISTS `index_books_lastReadAt` ON `books` (`lastReadAt`);
CREATE INDEX IF NOT EXISTS `index_books_coverHash` ON `books` (`coverHash`);

CREATE TABLE IF NOT EXISTS `book_sources` (
    `bookId` INTEGER NOT NULL,
    `originType` TEXT NOT NULL,
    `originUri` TEXT,
    `originDisplayPath` TEXT,
    `originMetaJson` TEXT,
    `localFileUri` TEXT,
    `originalFileName` TEXT NOT NULL,
    `fileHash` TEXT,
    `fileSize` INTEGER NOT NULL,
    `format` TEXT,
    `charset` TEXT NOT NULL,
    `fileLastModified` INTEGER NOT NULL,
    `attachedAt` INTEGER NOT NULL,
    `parserVersion` INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY(`bookId`),
    FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS `index_book_sources_originUri` ON `book_sources` (`originUri`);
CREATE INDEX IF NOT EXISTS `index_book_sources_fileHash` ON `book_sources` (`fileHash`);
CREATE INDEX IF NOT EXISTS `index_book_sources_originalFileName_fileSize` ON `book_sources` (`originalFileName`, `fileSize`);

CREATE TABLE IF NOT EXISTS `book_fingerprints` (
    `bookId` INTEGER NOT NULL,
    `fileHash` TEXT NOT NULL,
    `fileSize` INTEGER NOT NULL,
    `format` TEXT,
    `recordedAt` INTEGER NOT NULL,
    PRIMARY KEY(`bookId`, `fileHash`),
    FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS `index_book_fingerprints_fileHash` ON `book_fingerprints` (`fileHash`);

CREATE TABLE IF NOT EXISTS `book_tombstones` (
    `bookUuid` TEXT NOT NULL,
    `purgedAt` INTEGER NOT NULL,
    PRIMARY KEY(`bookUuid`)
);
CREATE INDEX IF NOT EXISTS `index_book_tombstones_purgedAt` ON `book_tombstones` (`purgedAt`);

CREATE TABLE IF NOT EXISTS `book_manifests` (
    `bookId` INTEGER NOT NULL,
    `tocJson` TEXT,
    `illustrationsJson` TEXT,
    PRIMARY KEY(`bookId`),
    FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS `chapters` (
    `bookId` INTEGER NOT NULL,
    `index` INTEGER NOT NULL,
    `title` TEXT NOT NULL,
    `startByteOffset` INTEGER NOT NULL,
    `byteLength` INTEGER NOT NULL,
    `resourcePath` TEXT,
    `charCount` INTEGER NOT NULL,
    `anchorId` TEXT,
    `remoteChapterId` TEXT,
    PRIMARY KEY(`bookId`, `index`),
    FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS `reading_progress` (
    `bookId` INTEGER NOT NULL,
    `resumeChapterIndex` INTEGER NOT NULL,
    `resumeCharOffset` INTEGER NOT NULL,
    `resumeChapterProgress` REAL NOT NULL,
    `resumeProgressPercent` REAL NOT NULL,
    `readChapterIndex` INTEGER NOT NULL,
    `readCharOffset` INTEGER NOT NULL,
    `readChapterProgress` REAL NOT NULL,
    `readProgressPercent` REAL NOT NULL,
    `updatedAt` INTEGER NOT NULL,
    PRIMARY KEY(`bookId`),
    FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS `reading_history` (
    `bookId` INTEGER NOT NULL,
    `startedAt` INTEGER NOT NULL,
    `endedAt` INTEGER NOT NULL,
    `startChapterIndex` INTEGER NOT NULL,
    `endChapterIndex` INTEGER NOT NULL,
    `startChapterTitle` TEXT,
    `endChapterTitle` TEXT,
    PRIMARY KEY(`bookId`, `startedAt`),
    FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS `index_reading_history_bookId_endedAt_startedAt` ON `reading_history` (`bookId`, `endedAt`, `startedAt`);
CREATE INDEX IF NOT EXISTS `index_reading_history_endedAt_startedAt` ON `reading_history` (`endedAt`, `startedAt`);

CREATE TABLE IF NOT EXISTS `categories` (
    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    `name` TEXT NOT NULL,
    `displayOrder` INTEGER NOT NULL,
    `createdAt` INTEGER NOT NULL,
    `autoRuleJson` TEXT,
    `updatedAt` INTEGER NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_name` ON `categories` (`name`);

CREATE TABLE IF NOT EXISTS `book_category_cross_ref` (
    `bookId` INTEGER NOT NULL,
    `categoryId` INTEGER NOT NULL,
    PRIMARY KEY(`bookId`, `categoryId`),
    FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
    FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS `index_book_category_cross_ref_categoryId` ON `book_category_cross_ref` (`categoryId`);

CREATE TABLE IF NOT EXISTS `bookshelf_state` (
    `id` INTEGER NOT NULL,
    `selectedCategoryId` INTEGER,
    PRIMARY KEY(`id`),
    FOREIGN KEY(`selectedCategoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
);
CREATE INDEX IF NOT EXISTS `index_bookshelf_state_selectedCategoryId` ON `bookshelf_state` (`selectedCategoryId`);

CREATE TABLE IF NOT EXISTS `bookmarks` (
    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    `bookmarkUuid` TEXT NOT NULL,
    `bookId` INTEGER NOT NULL,
    `chapterIndex` INTEGER NOT NULL,
    `charOffset` INTEGER NOT NULL,
    `chapterTitle` TEXT,
    `title` TEXT NOT NULL,
    `snippet` TEXT NOT NULL,
    `createdAt` INTEGER NOT NULL,
    FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE UNIQUE INDEX IF NOT EXISTS `index_bookmarks_bookmarkUuid` ON `bookmarks` (`bookmarkUuid`);
CREATE UNIQUE INDEX IF NOT EXISTS `index_bookmarks_bookId_chapterIndex_charOffset` ON `bookmarks` (`bookId`, `chapterIndex`, `charOffset`);

CREATE TABLE IF NOT EXISTS `remote_book_bindings` (
    `bookUuid` TEXT NOT NULL,
    `extensionId` TEXT NOT NULL,
    `remoteWorkId` TEXT NOT NULL,
    `remoteUrl` TEXT NOT NULL,
    `authorId` TEXT,
    `workStatus` TEXT NOT NULL,
    `remoteUpdatedAt` TEXT,
    `lastSyncedAt` INTEGER NOT NULL,
    `latestKnownChapterCount` INTEGER NOT NULL,
    `hasUnreadRemoteUpdate` INTEGER NOT NULL,
    PRIMARY KEY(`bookUuid`),
    FOREIGN KEY(`bookUuid`) REFERENCES `books`(`bookUuid`) ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE UNIQUE INDEX IF NOT EXISTS `index_remote_book_bindings_extensionId_remoteWorkId` ON `remote_book_bindings` (`extensionId`, `remoteWorkId`);

CREATE TABLE IF NOT EXISTS `remote_chapter_cache` (
    `bookUuid` TEXT NOT NULL,
    `chapterId` TEXT NOT NULL,
    `orderIndex` INTEGER NOT NULL,
    `groupId` TEXT,
    `groupTitle` TEXT,
    `title` TEXT NOT NULL,
    `remoteUpdatedAt` TEXT,
    `localFileName` TEXT NOT NULL,
    `contentHash` TEXT NOT NULL,
    `fetchedAt` INTEGER NOT NULL,
    `sanitizerVersion` INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY(`bookUuid`, `chapterId`),
    FOREIGN KEY(`bookUuid`) REFERENCES `books`(`bookUuid`) ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS `index_remote_chapter_cache_bookUuid_orderIndex` ON `remote_chapter_cache` (`bookUuid`, `orderIndex`);
