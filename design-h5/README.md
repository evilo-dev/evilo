# Evilo H5 prototype

A standalone Vue 3 prototype for reviewing navigation and page behavior before implementing them in Compose Multiplatform. It does not replace `evilo-web` or use the Kotlin modules, real plugins, or Room3.

## Open locally

Use Node.js 22.13 or later and pnpm 11.18.0. From the repository root:

```sh
pnpm --dir design-h5 install --frozen-lockfile
pnpm --dir design-h5 run dev
```

Open the local URL printed by Vite. To preview from a phone on the same trusted network, start the server with `pnpm --dir design-h5 run dev --host 0.0.0.0` and open the Network URL. Use `--port 5174` if you want to specify that port. Do not expose the development server to the public internet.

To review the static output, run `pnpm --dir design-h5 run build` and then `pnpm --dir design-h5 run preview`. The build goes to `design-h5/dist/`. Hash routes work on a static HTTP server without URL rewrites.

Covers, chapters, plugins, and works are local examples. The preview does not fetch source catalogs or assets, execute plugins, verify signatures, or launch an external player. Subscriptions, version checks, installations, reading positions and settings, work favorites, chapter bookmarks, update records, filters, and list positions are kept in memory. Reloading restores the examples. A hash URL still identifies the requested page or chapter. A chapter added during a demo check no longer exists after reload and opens the work details with a missing-chapter message.

## Navigation and page behavior

The same floating bottom capsule appears at narrow and wide widths, above the device safe area. The start button opens the media-type popup; the end button opens 更多 (More) with Settings and Plugin Management. Both popups open above their buttons and dismiss on Escape, an outside click, or browser Back if opened from the page. Choosing another type preserves the primary destination by ID when it is available and otherwise opens that type's Browse. Type changes do not check plugin sources or work updates.

`src/navigation.js` lists the primary destinations and favorite views for 漫画 (Manga), 小说 (Novel), 番剧 (Anime), and 影视剧 (Film & TV). All four destinations show only the selected type:

| Destination | Behavior |
| --- | --- |
| 浏览 (Browse) | Starts at 漫画. Each type keeps its plugin search, source filter, and list position. The plugin row opens its works; the separate Info action opens plugin details. The empty list still links to adding a source and to available plugins when a source is enabled. |
| 历史 (History) | Manga and novel list reading visits newest first. The work title opens details; 继续阅读 resumes from the saved page or section. Clearing History removes only the current type's visits, not work favorites, chapter bookmarks, or reading positions. Video History stays empty: simulated external open does not launch a player, and there is no playback feedback to record. |
| 作品更新 (Work Updates) | 模拟检查 checks only favorites of the visible type and does not contact plugin sources. The first successful check records existing chapter or episode IDs. A later check can add one example to 月台以外, 海风档案, or 轨道之后 for its type. Unavailable sources, incomplete lists, and the example authorization and version blocks are reported for the selected type. Removing a work favorite hides its update entries. Re-favoriting starts a new baseline without removing content already added by the demo. |
| 收藏 (Favorites) | Manga and novel have inline 书架 (Bookshelf) and 章节 (Chapters) views. Bookmark a chapter from the work's chapter list or the reader toolbar; the work need not be favorited. Remove individual bookmarks in Chapters. Work favorites, chapter bookmarks, and Work Updates are separate. Video types list only favorited works of that type. |

At the default font size, the capsule is 68 CSS px high, with 8 px of inner padding and 4 px between controls. If the slots do not fit, the middle section scrolls horizontally without moving the type and More buttons. The capsule and both popups blur what is behind them in browsers that support `backdrop-filter`. The fallback is an opaque gradient with the same lit edge and outer shadow. The capsule highlight moves between destinations; the type popup keeps a filled row and checkmark on the current type.

The capsule hides after 40 CSS px of scrolling toward later items beyond the first 32 px of a primary list. It comes back after 24 px of reverse scrolling, near the top, or when a capsule control receives keyboard focus. Popups, dialogs, the reader, and secondary screens do not drive its visibility. Page changes slide the body with separate opacity timing; the ordinary AppBar and capsule do not travel with it. Kind changes fade in place, as does the catalog body so its fixed controls stay put. Type and More popups scale from the side of the capsule that opened them and cannot receive input during exit. Reduced motion turns these animations off.

Plugin Management remains shared across media types. 检查版本 checks enabled example sources with installed plugins, not work updates. Pending versions open plugin details at the selected release, and installing still requires confirmation. Settings retains the system, light, and dark theme choices and About.

Manga and novel update and bookmark links open the named chapter at its first page or section and return to the list that opened it. A video update opens details for the named episode or feature and shows a simulated external-open notice. `/#/history`, `/#/favorites`, `/#/favorites/shelf`, and `/#/my/updates` still open on the default media type. Old work and reader links under those paths (and `/#/my/work/…`) pick the work's type and retain the requested chapter. `/#/my` opens the default type's Favorites. `/more`, `/more/settings`, `/more/about`, `/more/sources…`, and `/more/plugins…` still reach their settings or management pages. Older `/browse/:kind/sources…` links keep their Browse return type without filtering source catalogs.

## Manual review

1. Switch from 漫画 → 历史 to 小说 and then 影视剧 without leaving History. Check that only the current type's data appears and that video explains why there are no viewing records. Return to 漫画 and clear its visits; 小说 visits, favorites, and the manga reading position should remain. Return to Browse and confirm each type's search and source filter are retained.
2. Bookmark two chapters in the work detail or reader for 月台以外. Open 漫画 → 收藏 → 章节, open a bookmark and confirm its chapter title and first page, then use Back to return to Chapters. Remove one bookmark without affecting the other, the Bookshelf entry, or Work Updates. Switch Chapters to 小说 and then to 番剧; Favorites should stay selected, but 番剧 has no Chapters view.
3. On 漫画 → 作品更新, choose 模拟检查 twice and open 清晨的月台. Check the first page and Back focus. Switch to 小说 or 番剧 and confirm no check has run for that type; manually repeat for 清晨的潮汐 or 返航讯号. The episode only shows a simulated notice. Check again for duplicates. Try `/#/my/updates/work/moon-platform/read/unknown-chapter` to review the missing-chapter prompt and fallback Back.
4. From any primary destination, open 更多 → 插件管理. Check pending versions, confirm a version change, and review plugin sources. Back from management should return to the primary page that opened it. Try `/#/favorites/work/late-rain` and `/#/more/about` directly and check Back to Film & TV Favorites and Settings, respectively.
5. Compare 320px, 390px, and 600px widths and landscape. At 320px, scroll the middle slots and check that the two end controls stay put. Bookmark at least ten manga chapters across several works if you need a longer primary list. In Chapters, scroll down and then back up; the capsule should hide and return without moving the AppBar. Open both popups over a list with visible rows and compare the background blur, panel edges, and selected type in light and dark. Use Tab, Escape, and browser Back, then repeat with reduced motion. Switching the Settings theme should not reset the selected type, reading options, or bookmarks.
