import { describe, it, expect, beforeEach } from 'bun:test';
import {
    validateInboundCommand,
    setupInboundBridge,
    markInboundReady,
    handleReaderCommand,
    _resetInboundBridgeForTesting,
    Bridge,
    type ReaderInboundCommand
} from './bridge';

describe('WebReader Bridge & Inbound Validation', () => {
    beforeEach(() => {
        _resetInboundBridgeForTesting();
    });

    describe('validateInboundCommand', () => {
        it('should validate legal NAVIGATE command', () => {
            const cmd = {
                type: 'NAVIGATE',
                requestId: 1,
                chapterIndex: 0,
                url: 'https://reader.aperire.local/books/b1/ch0.xhtml?__chapter=0',
                direction: 'next',
                toEnd: false
            };
            expect(validateInboundCommand(cmd)).toBe(true);
        });

        it('should reject NAVIGATE with negative chapterIndex', () => {
            const cmd = {
                type: 'NAVIGATE',
                requestId: 1,
                chapterIndex: -1,
                url: 'https://reader.aperire.local/books/b1/ch0.xhtml'
            };
            expect(validateInboundCommand(cmd)).toBe(false);
        });

        it('should reject NAVIGATE with missing requestId', () => {
            expect(validateInboundCommand({ type: 'NAVIGATE', chapterIndex: 0 })).toBe(false);
        });

        it('should validate legal in-chapter NAVIGATE command', () => {
            const cmd = {
                type: 'NAVIGATE',
                requestId: 12,
                chapterIndex: 2,
                initialProgress: 0.5
            };
            expect(validateInboundCommand(cmd)).toBe(true);
        });

        it('should validate CONFIGURE_BOOK and RESET_STAGE commands', () => {
            expect(validateInboundCommand({
                type: 'CONFIGURE_BOOK',
                bookUuid: 'uuid-1',
                totalChapters: 10,
                minChapterIndex: 0,
                chapterUrls: ['https://reader.aperire.local/books/uuid-1/ch0.xhtml?__chapter=0']
            })).toBe(true);
            expect(validateInboundCommand({ type: 'CONFIGURE_BOOK', bookUuid: 'uuid-1' })).toBe(false);
            expect(validateInboundCommand({ type: 'RESET_STAGE' })).toBe(true);
        });

        it('should validate styling and typography commands', () => {
            expect(validateInboundCommand({ type: 'APPLY_PALETTE', bgHex: '#fff', fgHex: '#000' })).toBe(true);
            expect(validateInboundCommand({ type: 'APPLY_PALETTE', bgHex: 123 })).toBe(false);

            expect(validateInboundCommand({ type: 'APPLY_TYPOGRAPHY', fontSizePx: 18, lineHeight: 1.5 })).toBe(true);
            expect(validateInboundCommand({ type: 'APPLY_TYPOGRAPHY', fontSizePx: '18' })).toBe(false);

            expect(validateInboundCommand({ type: 'SEEK_IN_CHAPTER', progress: 0.4, page: 5, mode: 'preview' })).toBe(true);
            expect(validateInboundCommand({ type: 'SEEK_IN_CHAPTER', progress: 0.4, mode: 'commit' })).toBe(true);
            expect(validateInboundCommand({ type: 'SEEK_IN_CHAPTER', progress: 0.4, mode: 'cancel' })).toBe(true);
            expect(validateInboundCommand({ type: 'SEEK_IN_CHAPTER', progress: '0.4' })).toBe(false);
            expect(validateInboundCommand({ type: 'SEEK_IN_CHAPTER', progress: 0.4, mode: 'invalid' })).toBe(false);
        });
    });

    describe('Inbound Command Replay Exception Isolation', () => {
        it('should continue replaying subsequent commands when one command throws', () => {
            const executed: string[] = [];
            const dispatcher = (cmd: ReaderInboundCommand) => {
                if (cmd.type === 'APPLY_PALETTE') {
                    throw new Error('Simulated theme parse failure');
                }
                executed.push(cmd.type);
            };

            handleReaderCommand(JSON.stringify({ type: 'APPLY_PALETTE', bgHex: '#fff', fgHex: '#000' }));
            handleReaderCommand(JSON.stringify({
                type: 'NAVIGATE',
                requestId: 10,
                chapterIndex: 1,
                url: 'https://reader.aperire.local/books/b1/ch1.xhtml',
                direction: 'next',
                toEnd: false
            }));
            handleReaderCommand(JSON.stringify({ type: 'TURN_PAGE', forward: true }));

            setupInboundBridge(dispatcher);
            markInboundReady();

            expect(executed).toEqual(['NAVIGATE', 'TURN_PAGE']);
        });
    });

    describe('Progress Outbound Safeguards', () => {
        it('Bridge.onProgressUpdate should block invalid or negative chapterIndex', () => {
            const events: any[] = [];
            const hadWindow = 'window' in globalThis;
            const originalWindow = (globalThis as any).window;

            try {
                (globalThis as any).window = {
                    ReaderBridge: {
                        onNativeEvent: (type: string, json: string) => {
                            events.push({ type, data: JSON.parse(json) });
                        }
                    }
                };

                Bridge.onProgressUpdate(0.5, 0, undefined, 1, 10, true);
                Bridge.onProgressUpdate(0.5, 0, -1, 1, 10, true);
                Bridge.onProgressUpdate(0.5, 0, NaN as any, 1, 10, true);
                expect(events.length).toBe(0);

                Bridge.onProgressUpdate(0.5, 2, 3, 1, 10, true);
                expect(events.length).toBe(1);
                expect(events[0].type).toBe('PROGRESS_CHANGED');
                expect(events[0].data.epoch).toBe(0);
                expect(events[0].data.chapterIndex).toBe(3);
                expect(events[0].data.blockIndex).toBe(2);

                Bridge.onProgressUpdate(0.6, 2, 3, 1, 10, true, 42);
                expect(events.length).toBe(2);
                expect(events[1].data.epoch).toBe(42);
            } finally {
                if (hadWindow) {
                    (globalThis as any).window = originalWindow;
                } else {
                    delete (globalThis as any).window;
                }
            }
        });

        it('Bridge.onProgressUpdate throttles rapid same-page scroll updates while keeping page jumps immediate', async () => {
            const events: any[] = [];
            const hadWindow = 'window' in globalThis;
            const originalWindow = (globalThis as any).window;
            const origRaf = (globalThis as any).requestAnimationFrame;
            const origCancelRaf = (globalThis as any).cancelAnimationFrame;

            try {
                (globalThis as any).requestAnimationFrame = (cb: FrameRequestCallback) =>
                    setTimeout(() => cb(performance.now()), 0) as unknown as number;
                (globalThis as any).cancelAnimationFrame = (id: number) =>
                    clearTimeout(id as unknown as ReturnType<typeof setTimeout>);
                (globalThis as any).window = {
                    ReaderBridge: {
                        onNativeEvent: (type: string, json: string) => {
                            events.push({ type, data: JSON.parse(json) });
                        }
                    }
                };

                // First non-immediate update dispatches on next rAF
                Bridge.onProgressUpdate(0.10, 0, 1, 1, 10, false);
                await new Promise((r) => setTimeout(r, 10));
                expect(events.length).toBe(1);

                // Burst of same-page scroll updates within 100ms is coalesced instead of spamming every frame
                Bridge.onProgressUpdate(0.11, 0, 1, 1, 10, false);
                Bridge.onProgressUpdate(0.12, 0, 1, 1, 10, false);
                Bridge.onProgressUpdate(0.13, 0, 1, 1, 10, false);
                await new Promise((r) => setTimeout(r, 15));
                expect(events.length).toBe(1);

                // Crossing to page 2 bypasses throttle and flushes on next rAF
                Bridge.onProgressUpdate(0.20, 1, 1, 2, 10, false);
                await new Promise((r) => setTimeout(r, 15));
                expect(events.length).toBe(2);
                expect(events[1].data.currentPage).toBe(2);
            } finally {
                _resetInboundBridgeForTesting();
                (globalThis as any).requestAnimationFrame = origRaf;
                (globalThis as any).cancelAnimationFrame = origCancelRaf;
                if (hadWindow) {
                    (globalThis as any).window = originalWindow;
                } else {
                    delete (globalThis as any).window;
                }
            }
        });
    });
});
