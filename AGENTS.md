# Repository Guidelines

## Project Structure & Module Organization
- Modules: `app` (client) and `3dviewer` (Compose point-cloud viewer library) in `settings.gradle.kts`.
- App entry: `app/src/main/java/com/ysight/fieldscope3d/MainActivity.kt`; theming in `app/src/main/java/com/ysight/fieldscope3d/ui/theme`.
- Assets: `app/src/main/assets` (`sample.ply`, `20251125_2_local.ply`).
- Library code: `3dviewer/src/main/java` with `api` and `loader`; tests under each module’s `src/test/java` and `src/androidTest/java`.

## Language Guidelines
- All explanations, comments, generated documentation, and conversational responses must be in Japanese unless explicitly asked otherwise.
- Code should remain in its original language (Kotlin, Java, C++, etc.) but comments inside code should also be written in Japanese unless specified.
- コード内のコメントは、日本語でわかりやすく、背景や意図が伝わるように簡潔に記述すること。

## Build, Test, and Development Commands
- `./gradlew assembleDebug` builds debug APKs; `./gradlew :app:installDebug` installs to device/emulator.
- `./gradlew test` JVM unit tests; `./gradlew connectedAndroidTest` Compose UI/instrumentation (device/emulator required).
- `./gradlew lint` Android lint (keep zero warnings).

## Coding Style & Naming Conventions
- Kotlin 2.x + Java 11; 4-space indent; no wildcard imports.
- Compose: hoist state, prefer immutable UI models, keep `@Composable` functions small and PascalCase.
- Naming: `camelCase` (functions/vars), `PascalCase` (types), `snake_case` (resources); packages `com.ysight.fieldscope3d` and `com.ysight.a3dviewer`.
- コード効率よりも読みやすさ・メンテナンス性を優先し、意図が明確で追いやすい実装にすること。

## MVVM Architecture Guidelines (Android + Jetpack Compose)
- Follow MVVM for every screen; unidirectional flow: UI → event → ViewModel → state → UI.
- **View (Composables):** UI logic only; no data/business/parsing or repo access. Read immutable UI state from ViewModel and send events via callbacks (`onClick`/`onAction`).
- **ViewModel:** Holds state via StateFlow/MutableStateFlow/UI models; handles validation, business logic, orchestration. No Android `Context` unless an `AndroidViewModel` is required. No Composable APIs. Expose state as Flow/LiveData and emit one-off events via channels.
- **Model / Repository:** Own data sources (files/assets/loaders/sensors). ViewModel never touches raw files/DB/loaders; point-cloud parsing stays in repositories or `3dviewer` loader package.
- **State Management:** Prefer immutable `data class ScreenState`; mutate state inside ViewModel; mutable UI state only for transient view-only values.
- **Navigation:** ViewModel emits navigation intents; Composables perform navigation.
- **Dependency Injection:** Provide repositories through ViewModel constructors.
- **3D Viewer Integration:** Repositories parse/load point clouds, ViewModel interprets user actions and updates state, Composables render and forward interactions.

## Testing Guidelines
- JUnit4 unit tests in `src/test/java`; mock dependencies when possible; reference assets via stable paths.
- Compose UI/instrumentation tests in `src/androidTest/java` with Espresso/Compose APIs.
- For UI/parser changes, run `./gradlew test connectedAndroidTest lint`; name tests `FeatureNameTest`; methods like `doesThing_whenCondition`.

## Commit & Pull Request Guidelines
- Commits: short, imperative subjects; merge commits follow `Merge pull request #<id> from <branch>`.
- PRs: summary, impacted modules, screenshots/recordings for UI/3D changes, validation steps (commands/devices), linked issues, perf/memory notes.

## Security & Configuration Tips
- Keep SDK paths/secrets in `local.properties` or env vars; avoid committing proprietary assets.
- Update ProGuard/consumer rules when adding public APIs in `3dviewer`; document required keep rules.
