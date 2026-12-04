# Komi Store UI adaptation

Reference: https://github.com/komi-store/komi-store

Revision inspected: `fc65863bd0b3583b288d3d72a755a22f9c8059f9`.

This project adapts the current Classic visual system rather than importing Komi's independent KMP application and replacing Vyxel's services. Layout references include:

- `core/presentation/.../cards/KomiRepoCard.kt`: icon, owner/name, description, metadata and footer hierarchy.
- `core/presentation/.../bars/KomiTabCard.kt`: inspected as an initial navigation reference. The owner subsequently requested Vyxel's original dock, which is retained unchanged instead.
- `core/presentation/.../personality/classic/ClassicShape.kt`: 16 dp panel / 12 dp small corner scale.
- `core/presentation/.../personality/classic/ClassicType.kt`: Nunito, bold titles and compact text roles.

Adapted implementations are in `store/KomiUi.kt`, `StoreComponents.kt`, `StoreTheme.kt` and the shared detail page. `StoreNavigation.kt` is copied unchanged from the original Vyxel project. The screens use Vyxel models, callbacks, translations and existing theme colors. Vyxel's special skins retain their fonts, shapes, effects and license enforcement.

Komi's name, logo, backend, account system, app package and unrelated Manga personality are not substituted for Vyxel's. Bundled upstream screenshots describe an older UI and were used only as secondary references.

Apache-2.0 license is included as `LICENSE`. Nunito's separate OFL notice is in `../fonts/Nunito-OFL.txt`.
