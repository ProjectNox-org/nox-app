<p align="center">
  <img src="https://raw.githubusercontent.com/ProjectNox-org/.github/main/assets/brand/nox-emblem.webp" alt="Emblema oficial do Project Nox" width="96" />
</p>

<h1 align="center">Project Nox App</h1>

<p align="center">
  <strong>Versão atual: <code>0.3.0 — BETA</code> (Pre-release)</strong> · <code>ProjectNox-org/project-nox-app</code>
</p>

<p align="center">
  Leitor unificado e código aberto de <strong>Mangás, Animes e Light Novels</strong> para Android.<br />
  Unified open-source <strong>Manga, Anime, and Light Novel</strong> reader for Android.
</p>

<p align="center">
  <a href="#-português-brasil">🇧🇷 Português (Brasil)</a> ·
  <a href="#-english">🇺🇸 English</a> ·
  <a href="https://github.com/ProjectNox-org/project-nox-app/releases/tag/v0.3.0">📥 Download 0.3.0 BETA</a>
</p>

<p align="center">
  <strong>Distribuição oficial 100% gratuita · Official distribution is 100% free</strong>
</p>

---

## 🇧🇷 Português (Brasil)

> **Aviso de versão BETA (`v0.3.0`):** esta é a primeira compilação **BETA pública** do Project Nox App após o encerramento da fase alfa (`0.2.x`). Recomenda-se realizar um **backup local antes de atualizar** e relatar eventuais bugs pela aba [Issues](https://github.com/ProjectNox-org/project-nox-app/issues).

### 📥 Download (0.3.0 BETA)

Acesse a página oficial de [**Releases — Project Nox 0.3.0 — BETA**](https://github.com/ProjectNox-org/project-nox-app/releases/tag/v0.3.0):

- **Recomendado (todos os dispositivos compatíveis):** [`Project-Nox-0.3.0-universal.apk`](https://github.com/ProjectNox-org/project-nox-app/releases/download/v0.3.0/Project-Nox-0.3.0-universal.apk)
- **APKs por arquitetura:**
  - `Project-Nox-0.3.0-arm64-v8a.apk` — smartphones Android modernos (ARM 64-bit)
  - `Project-Nox-0.3.0-armeabi-v7a.apk` — aparelhos ARM 32-bit
  - `Project-Nox-0.3.0-x86_64.apk` — emuladores/tablets x86 64-bit
  - `Project-Nox-0.3.0-x86.apk` — emuladores/dispositivos x86 32-bit
- **Integridade:** verifique o hash oficial no arquivo `SHA256SUMS.txt` anexado na release.
- **Requisitos:** Android **8.0 (API 26)** ou superior.
- **Upgrade:** mantenha a mesma assinatura entre versões oficiais. Se você instalou anteriormente um APK local assinado com chave de debug, faça backup e reinstale o APK oficial assinado.

### O que é o Project Nox App

Construído a partir do [**Yomotsu**](https://github.com/kiritsuguxs/yomotsu) — reunindo [**Mihon**](https://github.com/mihonapp/mihon), [**Aniyomi**](https://github.com/aniyomiorg/aniyomi) e suporte completo a **Light Novels** — o Project Nox App integra os três tipos de mídia em uma interface única:

- **Mangás:** extensões compatíveis com Mihon/Tachiyomi, leitor paginado e webtoon, agrupamento/mesclagem de obras entre múltiplas fontes e OCR + tradução automática integrada no leitor e nos downloads.
- **Animes:** extensões compatíveis com Aniyomi/Yūzōnō, player nativo **libmpv**, seleção de qualidade/áudio/legendas, downloads offline e Google Cast.
- **Light Novels:** plugins no padrão LNReader, leitor customizável, síntese de voz (TTS), importação/exportação de EPUB e tradução automática com revisão contextual.

### Principais recursos da versão 0.3.0 BETA

- **OCR e Tradução Automática Avançada (Mangás & Novels):**
  - 9 modos/motores de OCR (`AUTO_SMART`, `ML_KIT`, `PADDLE_OCR`, `DBNET_HYBRID` locais/offline e provedores online opcionais configurados pelo usuário).
  - 10 motores de tradução: **Google Tradutor** (gratuito), **MyMemory** (gratuito), **Google ML Kit** (100% offline), **Google Gemini**, **Groq Cloud**, **DeepL**, **Azure AI Translator**, **DeepSeek**, **LibreTranslate** e **API Customizada** (`OpenAI / Ollama / OpenRouter`).
  - Pós-edição voltada a português brasileiro (`PT-BR`), paralelismo adaptativo configurável com controle térmico/memória, retomada por checkpoints e diagramação aprimorada em balões e caixas de narração.
- **Identidade Visual, Layouts e Personalização:**
  - 5 estilos de layout independentes de navegação (**Nox**, **Yōkai**, **Tadami**, **Komikku** e **Mihon**).
  - Dezenas de paletas de cores (incluindo temas exclusivos Project Nox, paletas Tadami e comunidade Linux como Catppuccin, Dracula, Gruvbox, Rose Pine, Everforest e Kanagawa).
  - 19 planos de fundo disponíveis (fundos cósmicos/shaders animados, fundos estáticos em alta resolução e suporte a **PNG/GIF customizado**).
- **Discord Rich Presence:**
  - Hierarquia visual com destaque para o título da obra, capítulo/episódio/página/% e estado específico por mídia (Mangá, Anime, Novel e Navegação).
  - Enquadramento 1:1 de capas sem corte/distorção, congelamento de cronômetro ao pausar animes, supressão automática em conteúdo adulto (+18) e Modo Incógnito.
  - Autenticação via **OAuth2 PKCE** (sem captura de senha/WebView e sem Client Secret embutido) com suporte opcional a bridge RPC autorizado pelo usuário.
- **Nuvem Telegram & Descoberta:**
  - **Nuvem Telegram** (TDLib + Bot API) com deduplicação por hash/capítulo, envio em tópicos de fóruns e **Telegram Drive** para backups e exportações no próprio chat.
  - Aba **Feed / Descobrir** paginada com controle de concorrência e opção de fixar seções personalizadas (Recentes, Populares e Buscas Salvas), além de tela de Atualizações v2 e busca em Fontes.
- **Privacidade & Repositórios de Extensões:**
  - **Zero telemetria** (`TELEMETRY_INCLUDED = false`).
  - **Sem repositórios pré-configurados:** por padrão, nenhum índice/catálogo externo vem ativado ou pré-instalado. Caso deseje utilizar extensões, adicione manualmente suas próprias URLs em **Navegar → Extensões**.

### Compilando do código-fonte

Requisitos: **JDK 21**, **Android SDK 37**, **NDK 28.2.13676358** e **CMake 3.22.1**.

```sh
git clone https://github.com/ProjectNox-org/project-nox-app.git
cd project-nox-app
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew :app:assembleDebug
```

Para compilar release assinada com sua própria keystore: configure `storeFile`, `storePassword`, `keyAlias` e `keyPassword` em `local.properties` (ou variáveis equivalentes) e execute `./gradlew assembleRelease -Penable-updater`.

---

## 🇺🇸 English

> **BETA Release Notice (`v0.3.0`):** this is the first **public BETA (`Pre-release`)** of Project Nox App following the end of the alpha cycle (`0.2.x`). Always create a **local backup before upgrading**, and report app bugs under [Issues](https://github.com/ProjectNox-org/project-nox-app/issues).

### 📥 Download (0.3.0 BETA)

Visit the official [**Releases — Project Nox 0.3.0 — BETA**](https://github.com/ProjectNox-org/project-nox-app/releases/tag/v0.3.0) page:

- **Recommended (all supported devices):** [`Project-Nox-0.3.0-universal.apk`](https://github.com/ProjectNox-org/project-nox-app/releases/download/v0.3.0/Project-Nox-0.3.0-universal.apk)
- **Architecture-specific APKs:**
  - `Project-Nox-0.3.0-arm64-v8a.apk` — modern Android phones (ARM 64-bit)
  - `Project-Nox-0.3.0-armeabi-v7a.apk` — ARM 32-bit devices
  - `Project-Nox-0.3.0-x86_64.apk` — x86 64-bit emulators / tablets
  - `Project-Nox-0.3.0-x86.apk` — x86 32-bit emulators / devices
- **Checksums:** verify APK integrity against `SHA256SUMS.txt` attached to the release.
- **Minimum requirement:** Android **8.0 (API 26)** or newer.
- **Upgrading:** signatures must match across versions. If you previously installed a locally signed debug build, back up your library first before installing the official signed release.

### What Project Nox App Is

Built on [**Yomotsu**](https://github.com/kiritsuguxs/yomotsu) — combining [**Mihon**](https://github.com/mihonapp/mihon), [**Aniyomi**](https://github.com/aniyomiorg/aniyomi), and **Light Novel** reading — Project Nox App unifies all three media types in a single app:

- **Manga:** Mihon/Tachiyomi-compatible extensions, paged & webtoon readers, cross-source series merging, and integrated OCR + translation in both reader and downloads.
- **Anime:** Aniyomi/Yūzōnō-compatible extensions, native **libmpv** player with track/quality selection, offline downloads, and Google Cast.
- **Light Novels:** LNReader-compatible plugins, customizable reader typography, TTS, EPUB import/export, and integrated chapter translation.

### Highlights in 0.3.0 BETA

- **OCR & Translation Engine Suite:**
  - 9 OCR engines (`AUTO_SMART`, `ML_KIT`, `PADDLE_OCR`, `DBNET_HYBRID` locally offline plus optional user-configured online OCR APIs).
  - 10 translation backends: **Google Translate**, **MyMemory**, **Google ML Kit** (100% offline), **Google Gemini**, **Groq Cloud**, **DeepL**, **Azure AI Translator**, **DeepSeek**, **LibreTranslate**, and **Custom OpenAI / Ollama / OpenRouter APIs**.
  - Adaptive bounded concurrency with memory/thermal safeguards, persistent checkpoint recovery, and speech-bubble / narration box layout shaping.
- **UI Layouts, Themes & Backgrounds:**
  - 5 independent navigation layouts (**Nox**, **Yōkai**, **Tadami**, **Komikku**, and **Mihon**).
  - Extensive theme catalog (Project Nox palettes, Tadami themes, and Linux community palettes including Catppuccin, Dracula, Gruvbox, Rose Pine, Everforest, and Kanagawa).
  - 19 background options including animated shaders, static artwork, and **custom PNG/GIF backgrounds**.
- **Discord Rich Presence:**
  - Media-aware visual hierarchy highlighting series title, chapter/episode/page/percentage, 1:1 non-cropped cover framing, frozen elapsed timer on anime pause, and automatic privacy suppression for NSFW (+18) and Incognito mode.
  - Authorized **OAuth2 PKCE** flow (no WebView token scraping, no embedded Client Secret) with optional user-configured RPC companion bridge.
- **Telegram Cloud, Telegram Drive & Discovery:**
  - TDLib + Bot API cloud library sync with SHA-256 deduplication, forum topic support, and **Telegram Drive** for backup & file storage.
  - Paginated discovery **Feed** with concurrency protection plus optional user-pinned sections (Latest, Popular, Saved Search), Updates v2, and direct Sources search.
- **Privacy & Extension Policy:**
  - **Zero telemetry** (`TELEMETRY_INCLUDED = false`).
  - **No pre-configured extension stores:** no third-party catalog or extension repository ships enabled by default. Users can add repositories manually under **Browse → Extensions**.

### Building from Source

Requirements: **JDK 21**, **Android SDK 37**, **NDK 28.2.13676358**, and **CMake 3.22.1**.

```sh
git clone https://github.com/ProjectNox-org/project-nox-app.git
cd project-nox-app
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew :app:assembleDebug
```

---

## Suporte, Projetos Relacionados & Créditos / Support, Related & Credits

- **App Issues & Melhorias:** [ProjectNox-org/project-nox-app/issues](https://github.com/ProjectNox-org/project-nox-app/issues) *(Template [Bug](https://github.com/ProjectNox-org/project-nox-app/issues/new?template=01_bug_report.yml) · [Melhoria](https://github.com/ProjectNox-org/project-nox-app/issues/new?template=02_improvement.yml))*
- **Pedidos e correções de fontes / Source requests:** [`ProjectNox-org/project-nox-requests`](https://github.com/ProjectNox-org/project-nox-requests)
- **Política de Privacidade / Privacy Policy:** [`PRIVACY.md`](PRIVACY.md)

### Créditos / Credits

- **Yomotsu** ([@kiritsuguxs](https://github.com/kiritsuguxs)) — base unificada de mangá, anime e novel sobre a qual o Project Nox App é construído.
- **Mihon / Tachiyomi** & **Aniyomi** — ecossistemas originais de leitura, vídeo e extensões.
- **Keiyoushi**, **LNReader**, **Tadami**, **Yōkai** & **Komikku** — ecossistemas, inspirações de interface e padrões compatíveis.
- **Project Nox** — identidade visual, engenharia adicional e manutenção deste fork.

### Licença / License

Distribuído sob a **Apache License 2.0** (`Apache-2.0`), preservando integralmente avisos de copyright, atribuições e licenças originais em [`LICENSE`](LICENSE) e [`NOTICE`](NOTICE). O Project Nox App é exclusivamente software cliente de código aberto e não hospeda, distribui nem comercializa obras de terceiros.

```text
Copyright (C) 2026 Project Nox Contributors
Copyright (C) 2024 The Mihon Open Source Project
Copyright (C) 2024 The Aniyomi Open Source Project
Copyright (C) 2026 Yomotsu Contributors
```
