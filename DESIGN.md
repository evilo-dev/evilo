# Evilo design brief

## Product
A cross-platform reader for manga and novels, and a player for anime and films. People choose their own plugin sources. Browsing, resuming and reading offline should work without the user having to understand a plugin session.

## Audience and voice
Readers move between touch, mouse and keyboard, often in long lists and multilingual works. Use short verbs and name the object of destructive actions. Keep English and Chinese labels equivalent.

## Mood
Content first. The cover and title identify the work; quiet surfaces group secondary information. Avoid lists of indistinguishable file icons and multiple competing actions.

## Brand
Design system source: `design-h5/` and the shared Compose components in `evilo-app/src/commonMain/kotlin/crow/evilo/ui/`. [Design system](docs/design-system.md) records the Material color roles, single-weight system type, rounded outline icons, layout and motion. The reference contains components, never application pages.

## References
Use Browse's fading section titles, the works list's cover geometry and the detail page's spacing. Keep the full-width details layout. Compact credits belong to the centered title, not a second card.

## Constraints
Support narrow windows, larger text, dark themes, reduced motion, keyboard focus and 48dp touch targets. No external assets in the reference. Never invent a cover or author, fetch an unapproved URL, or describe a partial list as complete.

## Decisions log
- 2027-01-02 — Offer explicit jumps with a return position. History yields to results while moving forward and returns on reverse scroll. A long press reveals the full value; only an explicit action copies it.
- 2027-01-02 — Keep category selection available during creation. Use quiet rounded rectangular tools for secondary actions and a distinct danger treatment for removal.

## Open questions
- Pagination assumption: the end action means the end of the loaded range, not a request for every remaining page.
