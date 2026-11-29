# Auditoria Técnica & Roteiro Inicial — Project Nox (`nox-app`)

- **Repositório:** `ProjectNox-org/nox-app` (fork nativo de `kiritsuguxs/yomotsu`)
- **Commit upstream base:** `f0818145b3e3ab6037820b9a060ab22bb4f68350` (`chore(release): prepare v0.22.4`)
- **Versão atual no fork (`main`):** `0.2.7` (`versionCode = 9`, tag `v0.2.7` pre-release)
- **Time responsável:** `Desenvolvimento` (`slug: desenvolvimento`, permissão `push`; proprietários da organização mantêm acesso `admin`)
- **Licença base:** `Apache-2.0` (preservada em `LICENSE` e `NOTICE`)

---

## 1. Arquitetura Android, SDK e Módulos Gradle

Projeto multi-módulo Gradle (`rootProject.name = "Mihon"` preservado internamente em `settings.gradle.kts` para estabilidade dos *type-safe project accessors*):

- **Stack principal (`gradle/libs.versions.toml` e `gradle/mihon.versions.toml`):**
  - Android Gradle Plugin `9.3.1` (`Gradle 9.6.1`) · Kotlin `2.4.10` · Java `17`
  - `minSdk = 26` (Android 8.0), `targetSdk = 36`, `compileSdk = 37.2`, `ndkVersion = 29.0.14206865` (`:dbnet-native` usa NDK `28.2.13676358` + CMake `3.22.1`)
  - Jetpack Compose BOM `2026.10.00`, Material 3, Voyager `2.2.21-1.10.3`, SQLDelight `2.3.2`, OkHttp `5.4.0`, Kotlinx Serialization `1.11.0`, `mpv-android-lib 0.1.14`, `ffmpeg-kit 1.18`, `torrentserver-aniyomi`, Google Cast `22.3.1`, Google ML Kit OCR/Translate, ONNX Runtime `1.21.1`, OpenCV `4.5.3`, QuickJS.
- **18 submódulos incluídos:**
  - `:app`, `:baseline-profile`, `:core-metadata`, `:core:archive`, `:core:common`, `:core:viewmodel`, `:data`, `:dbnet-native`, `:domain`, `:i18n`, `:i18n-aniyomi`, `:i18n-at`, `:ppocr-sdk`, `:presentation-core`, `:presentation-widget`, `:source-api`, `:source-local`, `:telemetry`.
- **Banco de dados e migrações SQLDelight (`data/src/main/sqldelight/tachiyomi/`):**
  - Tabelas em `tachiyomi/data/` (`mangas`, `chapters`, `history`, `categories`, `extension_store`, `sources`, `manga_sync`, `merge_group`, etc.) com `migrations/1.sqm` até `14.sqm`, validadas via `./gradlew verifySqlDelightMigration`.
- **Telemetria:** desativada por padrão (`Config.includeTelemetry = false` via `telemetry/src/noop/`).

---

## 2. Identidade Independente e Coexistência com Yomotsu

| Item | Configuração adotada |
|---|---|
| `applicationId` | `org.projectnox.nox` (`.dev`, `.debug`, `.foss`, `.benchmark`) |
| `namespace` interno | `eu.kanade.tachiyomi` *(preservado para estabilidade interna)* |
| `FileProvider` / `ShizukuProvider` | `${applicationId}.provider` e `${applicationId}.shizuku` |
| Deep links de repositório | `nox://extension-store` (+ compatibilidade `mihon://extension-store`, `tachiyomi://add-repo`) |
| OAuth de trackers | Mantidos `mihon://*-auth` e `app.mihon://comick-auth` exigidos pelos clientes OAuth; suporte a `org.projectnox.nox://comick-auth` |
| User-Agents HTTP de trackers | Atualizados para `ProjectNox` / `https://github.com/ProjectNox-org/nox-app` |
| Diretório padrão de armazenamento | `Nox/` (derivado de `MR.strings.app_name` em `AndroidStorageFolderProvider`) |
| Logs e cache | `nox_crash_logs.txt`, `nox_update_errors.txt`, `nox_restore_error.txt` |

---

## 3. Atualizador Interno (`AppUpdateChecker`) e Assinatura de Releases

- **Canal oficial:** `GITHUB_REPO = "ProjectNox-org/nox-app"` (`RELEASE_URL = "https://github.com/ProjectNox-org/nox-app/releases/tag/$RELEASE_TAG"`), ativado nas compilações CI com `-Penable-updater` (`BuildConfig.UPDATER_ENABLED = true`).
- **Fluxo completo preservado:**
  1. `MainActivity.CheckForUpdates()` verifica `api.github.com/repos/ProjectNox-org/nox-app/releases/latest` 3s após abertura.
  2. `AboutScreen` oferece verificação manual via **Procurar por atualizações** e atalhos diretos para Issues (`Reportar um problema` / `Sugerir uma melhoria`).
  3. `GetApplicationRelease` compara SemVer (ou `r<commit>` no build `preview`) contra a tag da release.
  4. `ReleaseServiceImpl` seleciona o APK da ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`, `foss` ou fallback padrão), baixado via `AppUpdateDownloadJob` (`update.apk`) e entregue ao instalador oficial via `NewUpdateScreenModel.installUpdate()`.
- **Regra obrigatória de assinatura:** nunca reutilizar chaves do Yomotsu. Manter sempre os 4 secrets exclusivos da organização em `ProjectNox-org/nox-app` (`storeFileBase64`, `storePassword`, `keyAlias`, `keyPassword`) para garantir atualizações *in-place* preservando biblioteca e dados do usuário.

---

## 4. Auditoria dos Ecossistemas de Extensões (Mangá, Anime e Novel)

Registrados automaticamente no primeiro uso via `SetupNoxExtensionStoresMigration`:

1. **`ProjectNox-org/manga-extensoes` (`index.pb`):** decodificado nativamente via `ExtensionStoreService.decodeProtoStore()` (Protobuf Mihon em gzip). **Compatível hoje.**
2. **`ProjectNox-org/anime-extensoes` (`index.pb`):** decodificado nativamente via `NetworkAniyomiExtensionStore` (Protobuf v2 com `isTorrent` e `sources`). **Compatível hoje.**
3. **`ProjectNox-org/novel-extensoes` (`.dist/plugins.min.json` e `index.pb`):**
   - `SetupNoxExtensionStoresMigration` registra intencionalmente `.dist/plugins.min.json` hoje porque `NovelExtensionManager.refreshAvailablePlugins()` (`NovelExtensionManager.kt:120-122`) decodifica o corpo HTTP estritamente como JSON (`List<NovelPlugin>`).
   - Para adotar o catálogo primário em Protobuf (`index.pb`, esquema `projectnox.novels.catalog.v1` comprimido em gzip) no aplicativo, será necessário implementar um decodificador `ProtoBuf` + detecção gzip (`0x1f8b`) em `NovelExtensionManager` nas próximas etapas.

---

## 5. Estratégia de Sincronização Controlada com o Upstream (`kiritsuguxs/yomotsu`)

1. Manter `upstream` em modo somente leitura (`git remote set-url --push upstream no_push`).
2. Integrar novidades via `git fetch upstream` + branch dedicada e PR revisada (`git merge --no-commit upstream/main`), nunca sobrescrevendo cegamente `main`.
3. Proteger em revisões de conflito: `app/build.gradle.kts`, `AppUpdateChecker.kt`, `SetupNoxExtensionStoresMigration.kt`, recursos visuais (`app/src/main/res/**`), `AndroidManifest.xml`, `.github/workflows/**`, `.github/ISSUE_TEMPLATE/**`, `README.md` e `NOTICE`.

---

## 6. Rebranding 0.2.8: renomeado x mantido

Renomeado (seguro):

- Nome exibido, `app_name`, `rootProject.name`, README/CHANGELOG e textos de UI/doação.
- Changelog oficial passou de `YOMOTSU_CHANGELOG.md` para `CHANGELOG.md`, que é o arquivo lido pelo workflow de release.
- Sentinela interno de tradução `YOMOTSUTERM` → `NOXTERM` (gerador, prompt, guard e testes atualizados em conjunto).
- Captions/tags da nuvem Telegram passam a ser escritas como `#NoxIndex`, `#Nox` e `#NoxNovel`.

Mantido por compatibilidade (não renomear sem migração):

- `applicationId` `org.projectnox.nox` e `namespace` `eu.kanade.tachiyomi` — mudar quebraria atualizações in-place, backups e chaves de preferências.
- `libyomotsu_dbnet.so` / `System.loadLibrary("yomotsu_dbnet")` — nome do binário nativo CMake.
- Leitura de `#YomotsuIndex` e `#YomotsuNovel` — garante que nuvens Telegram antigas continuem legíveis.
- `[[YOMOTSU_TERM_n]]` — limpeza de placeholders legados já salvos em novel.
- `NOTICE`, `LICENSE`, `README` (seção de créditos) e `docs/` históricos — atribuição de copyright/licença Apache-2.0.
