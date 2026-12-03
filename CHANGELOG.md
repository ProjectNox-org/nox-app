# Novidades do Project Nox App

Este arquivo documenta as mudanças relevantes de cada versão do **Project Nox App**.
O workflow oficial de lançamento utiliza automaticamente a seção da versão publicada.

## 0.3.0

# Project Nox 0.3.0 — BETA

---

## 🇧🇷 Português (Brasil)

> **Fase BETA (`Pre-release`):** marca o encerramento oficial da fase alfa (`0.2.x`) e consolida todo o ciclo local **Rodada 03.0–03.4** integrado com as melhorias estruturais de **`v0.2.8`–`v0.2.12`** em **`ProjectNox-org/project-nox-app`**.

### 📥 Download

**Recomendado para todos os dispositivos compatíveis:** [**`Project-Nox-0.3.0-universal.apk`**](https://github.com/ProjectNox-org/project-nox-app/releases/download/v0.3.0/Project-Nox-0.3.0-universal.apk) *(inclui todas as ABIs suportadas em um único pacote)*

Arquiteturas individuais também disponíveis na release junto ao arquivo de verificação `SHA256SUMS.txt`:

<!-- DOWNLOAD_ASSETS_TABLE -->

> **Nota sobre assinatura e atualização:** todas as compilações oficiais são assinadas no CI com a mesma chave pública de produção da série `0.2.x`. Faça um backup local antes de atualizar para uma versão BETA.

### 🚀 Destaques da Versão
- **Rebranding & Novo Repositório Oficial:** migração para **Project Nox App** (`ProjectNox-org/project-nox-app`), atualização completa das referências internas (`AppUpdateChecker`, `AboutScreen`, URLs de documentação/issues, templates do GitHub e `PRIVACY.md`) e canal de atualizações preparado para detectar releases **BETA (`Pre-release`)**.
- **Suíte Unificada de OCR e Tradução (Mangás e Novels):**
  - Integração dos módulos nativos `:dbnet-native` (`libyomotsu_dbnet.so` em `arm64-v8a`) e `:ppocr-sdk` com fallback inteligente (`AUTO_SMART`, `ML_KIT`, `PADDLE_OCR`, `DBNET_HYBRID`) garantindo compatibilidade em dispositivos `arm64-v8a`, `armeabi-v7a`, `x86_64` e `x86`.
  - Refatoração do motor gratuito **Google Tradutor** e inclusão do **MyMemory** (com suporte opcional a e-mail para ampliar cota diária), além de **Google ML Kit (Offline)**, **Google Gemini**, **Groq Cloud**, **DeepL**, **Azure AI Translator**, **DeepSeek**, **LibreTranslate** e **API Customizada (OpenAI / Ollama / OpenRouter)**.
  - **Configuração Zero-Fricção:** autorização transparente para tradutores online no primeiro uso mantendo preferência explícita do usuário, além de configuração automática dos melhores motores e preferências de tradução para Light Novels.
  - **Pós-edição PT-BR, Checkpoint & Paralelismo Adaptativo:** retomada automática de capítulos com OCR salvo em caso de throttling temporário, controle de paralelismo configurável (`TranslationConcurrencyController`) com proteção de RAM/temperatura e última auditoria de centralização/encaixe em balões e caixas de narração (`SmartTranslationBlock`, `BalloonTextShaper`).
- **Discord Rich Presence:**
  - Nova hierarquia visual inspirada no Komikku destacando o título da obra em primeiro plano seguida de capítulo/episódio/página/% para **Mangás**, **Animes** (com pausa congelada do cronômetro), **Novels** e **Navegação**.
  - Enquadramento 1:1 de capas com proteção de privacidade (NSFW +18, Modo Incógnito, URLs locais/Telegram), logon autorizado via **OAuth2 PKCE** (sem captura de senha/WebView e sem secret fixo) e bridge RPC opcional configurável pelo usuário. *(Observação transparente: sem bridge RPC externo ou presença nativa do cliente Discord móvel para essa plataforma, a exibição ao vivo depende do endpoint configurado pelo usuário.)*
- **Interface, Layouts, Temas e Planos de Fundo:**
  - 5 layouts independentes de navegação (**Nox**, **Yōkai**, **Tadami**, **Komikku**, **Mihon**), com barra inferior compatível com `GlobalProgressBanner`.
  - Catálogo expandido de paletas (`AppTheme`), incluindo **Nox Obsidian Purple**, paletas Tadami e comunidade Linux (Catppuccin, Dracula, Gruvbox, Rose Pine, Everforest, Kanagawa, Solarized).
  - **19 estilos de plano de fundo** (`NoxAppBackground`), incluindo fundos cósmicos/shaders animados, fundos estáticos e importação de **PNG/GIF customizados**.
- **Descoberta, Biblioteca e Consolidação (`v0.2.8`–`v0.2.12`):**
  - **Feed / Descobrir Unificado:** feed paginado com controle de concorrência para centenas de fontes (Mangá, Anime e Novel) combinado com seções personalizadas fixáveis (Recentes, Populares e Buscas Salvas).
  - **Biblioteca e Atualizações v2:** modo Yōkai (grid denso), lista única opcional, agrupamento dinâmico, filtros por mídia (`MediaFilterChips`) em Histórico/Atualizações, resumo de atualizações, filtro por fonte e badge `NOVO`.
  - **Nuvem Telegram & Telegram Drive:** proteção de cliente único TDLib, deduplicação SHA-256 em uploads, cache isolado por digest seguro e **Telegram Drive** para backups/exportações.
  - **Armazenamento Android 11+ & Privacidade:** permissão de acesso a arquivos corrigida com teste real de escrita e fallback seguro; **nenhum repositório de extensões vem pré-configurado** (`RemoveDefaultNoxExtensionStoresMigration`).

### 🔄 Correções de Compatibilidade e Migração
- Versionamento atualizado para `versionCode = 20` e `versionName = "0.3.0"`.
- Preservação integral das migrações SQLDelight (`15.sqm`–`17.sqm`) e validação do schema snapshot em CI.
- Filtro estrito de `.apk` no `ReleaseServiceImpl` evitando selecionar arquivos de checksum (`SHA256SUMS.txt`) como link de download no atualizador interno.

---

## 🇺🇸 English

> **BETA Phase (`Pre-release`):** marks the official end of the alpha cycle (`0.2.x`) and consolidates the full local **Rodada 03.0–03.4** engineering track together with all **`v0.2.8`–`v0.2.12`** structural improvements under **`ProjectNox-org/project-nox-app`**.

### 📥 Download

**Recommended for all supported devices:** [**`Project-Nox-0.3.0-universal.apk`**](https://github.com/ProjectNox-org/project-nox-app/releases/download/v0.3.0/Project-Nox-0.3.0-universal.apk) *(bundles all supported ABIs in a single installer)*

Per-architecture APKs are also attached alongside `SHA256SUMS.txt`:

<!-- DOWNLOAD_ASSETS_TABLE -->

> **Signing & Upgrade Note:** all official release APKs are signed in CI with the same production release key used by the `0.2.x` series. Always back up your library before upgrading to a BETA build.

### 🚀 Version Highlights
- **Rebranding & Official Repository Rename:** rebranded as **Project Nox App** (`ProjectNox-org/project-nox-app`), updated internal URLs (`AppUpdateChecker`, `AboutScreen`, documentation/issue links, GitHub templates, and `PRIVACY.md`), and updated the in-app release checker to support **BETA (`Pre-release`)** channels.
- **Unified OCR & Translation Suite (Manga & Novels):**
  - Integrated `:dbnet-native` (`libyomotsu_dbnet.so` on `arm64-v8a`) and `:ppocr-sdk` with smart offline fallbacks (`AUTO_SMART`, `ML_KIT`, `PADDLE_OCR`, `DBNET_HYBRID`) across `arm64-v8a`, `armeabi-v7a`, `x86_64`, and `x86`.
  - Overhauled the free **Google Translate** pipeline and added **MyMemory** (with optional email quota expansion), **Google ML Kit (Offline)**, **Google Gemini**, **Groq Cloud**, **DeepL**, **Azure AI Translator**, **DeepSeek**, **LibreTranslate**, and **Custom API (OpenAI / Ollama / OpenRouter)**.
  - **Zero-Friction Defaults:** transparent opt-in consent prompt for online manga translation matching the active engine and automatic best-engine defaults for Light Novels.
  - **PT-BR Post-Editing, Checkpointing & Adaptive Concurrency:** checkpointed resume after transient throttling, user-tunable concurrency (`TranslationConcurrencyController`) with memory/thermal guards, and refined speech-bubble / narration box centering and fitting (`SmartTranslationBlock`, `BalloonTextShaper`).
- **Discord Rich Presence:**
  - Komikku-inspired hierarchy putting the series title first followed by chapter/episode/page/% across **Manga**, **Anime** (with frozen pause elapsed timer), **Novels**, and **Navigation**.
  - Non-cropped 1:1 cover framing, automatic NSFW (+18) & Incognito privacy suppression, authorized **OAuth2 PKCE** flow (no WebView token scraping or embedded Client Secret), and optional user-configured RPC companion bridge.
- **UI Layouts, Themes & Custom Backgrounds:**
  - 5 independent navigation styles (**Nox**, **Yōkai**, **Tadami**, **Komikku**, **Mihon**) with `GlobalProgressBanner`-aware bottom bars.
  - Expanded theme catalog (`AppTheme`) including **Nox Obsidian Purple**, Tadami palettes, and Linux community palettes (Catppuccin, Dracula, Gruvbox, Rose Pine, Everforest, Kanagawa, Solarized).
  - **19 background options** including animated shaders, high-resolution static art, and **custom PNG/GIF backgrounds**.
- **Discovery Feed, Library & Consolidation (`v0.2.8`–`v0.2.12`):**
  - **Unified Discovery Feed:** bounded-concurrency paginated feed alongside optional pinned custom sections (Latest, Popular, Saved Searches).
  - **Library & Updates v2:** Yōkai dense grid, optional single-list view, dynamic grouping, media filter chips (`MediaFilterChips`) in History & Updates, Updates summary card, source filter, and `NOVO` badge.
  - **Telegram Cloud & Telegram Drive:** single-client TDLib safety, SHA-256 upload deduplication, digest-scoped page cache, and **Telegram Drive** for backups/exports.
  - **Android 11+ Storage & Privacy:** verified all-files write probe with safe fallback; **no extension repositories ship enabled by default** (`RemoveDefaultNoxExtensionStoresMigration`).

### 🔄 Compatibility & Migration Fixes
- Bumped `versionCode = 20` and `versionName = "0.3.0"`.
- Preserved all SQLDelight migrations (`15.sqm`–`17.sqm`) and schema snapshot checks in CI.
- Hardened `ReleaseServiceImpl` asset selection to strictly filter `.apk` files so checksum files (`SHA256SUMS.txt`) are never mistaken for an installer.

## 0.2.12

🇧🇷 **Português (Brasil)**

### 🛠️ Correções
- **Downloads voltaram a funcionar no Android 11+.** O app tinha perdido a permissão de acesso a todos os arquivos, então o sistema deixava criar a pasta do Nox mas recusava qualquer arquivo dentro dela. A permissão voltou (com atalho em Configurações > Dados), a verificação da pasta agora grava um arquivo de teste de verdade e, se a pasta escolhida não puder ser escrita, o app passa a usar o próprio diretório automaticamente.
- Trocar a pasta de armazenamento no meio do uso não deixa mais o app sem raiz até reiniciar.
- Corrigido travamento ao abrir a biblioteca quando ela carregava com muitas obras.
- Falha de download agora registra a causa real no log em vez de só "erro inesperado".

### 🔒 Privacidade
- Os repositórios de extensões não vêm mais ativados por padrão. Extensões já instaladas continuam funcionando; qualquer índice pode ser adicionado manualmente em Navegar > Extensões.

---

🇺🇸 **English**

### 🛠️ Fixes
- **Downloads work again on Android 11+.** The app had lost all-files access, so the system allowed creating the Nox folder but refused every file inside it. The permission is back (with a shortcut in Settings > Data), the folder check now writes a real test file, and an unusable folder falls back to the app directory automatically.
- Changing the storage folder while the app runs no longer leaves it without a root until restart.
- Fixed a crash when opening the library with a large collection.
- Download failures now log the real cause instead of only "unexpected error".

### 🔒 Privacy
- Extension repositories are no longer enabled by default. Installed extensions keep working; any index can still be added manually under Browse > Extensions.

## 0.2.11

🇧🇷 **Português (Brasil)**

### 🛠️ Correções
- Obras mescladas param de desaparecer: o tipo do grupo vem do registro persistido (não da fonte viva), o dedupe das Atualizações cobre mangá, anime e novel, e o refresh não sobrescreve mais o grupo com leitura antiga.
- Backups: o tipo de mídia por obra agora é salvo e restaurado, notas locais não são mais apagadas por valores vazios, categorias são reescritas por completo, tracks usam os dados do backup e o restore não dispara ping-pong de sincronização.
- Sync WebDAV: ETag só é gravado após um envio bem-sucedido, 404 republica o backup, 412 refaz o merge com retry, execuções simultâneas ficam serializadas e HTTP sem TLS é recusado.
- Downloads: anime não usa mais o mesmo ID de notificação do mangá, pausar uma fila pausa todas, capítulos de novel são enfileirados de forma única e cancelados de verdade, e a publicação do arquivo é atômica (sem `.tmp` órfão).
- Novel: plugin travado estoura timeout em vez de congelar a leitura, respostas grandes são limitadas, HTML passa por sanitização com allowlist de imagens, EPUB malformado não crasha e arquivos grandes deixam de estourar memória.
- Telegram: páginas só são lidas dentro da própria pasta do capítulo, downloads concorrentes são cancelados corretamente e o restore da nuvem pagina com cancelamento.
- Índices novos em `chapters(date_fetch)`, `read`, `bookmarks` e `merge_group(content_type)` para Atualizações e busca mais rápidas.

### ✨ Novidades
- Light novels agora podem ser buscadas e vinculadas em AniList, MAL, Kitsu, Shikimori e Bangumi; o tipo (mangá/novel/anime) fica gravado no track.
- **Telegram Drive**: use o chat já configurado como armazenamento de arquivos — envie backup, liste, baixe e apague em Configurações > Telegram Drive.
- Busca direta na aba Fontes do Browse.
- Layout de biblioteca no estilo Yōkai (grid denso, capa 2:3, badges compactos), selecionável nas configurações.
- Banner de progresso deixa de cobrir o fim das listas e o seletor Mangá/Anime/Novel recolhe com o scroll.

---

🇺🇸 **English**

### 🛠️ Fixes
- Merged entries stop disappearing: the group type comes from the persisted record (not the live source), Updates dedupe covers manga, anime and novel, and a refresh can no longer overwrite the group with a stale read.
- Backups: the per-entry media type is now saved and restored, local notes are no longer wiped by empty values, categories are rewritten completely, tracks use the backup data, and restore no longer causes sync ping-pong.
- WebDAV sync: the ETag is only stored after a successful upload, a 404 republishes the backup, a 412 re-merges with retry, concurrent runs are serialized, and plain HTTP is rejected.
- Downloads: anime no longer reuses the manga notification id, pausing one queue pauses all of them, novel chapters are enqueued uniquely and cancelled for real, and file publication is atomic (no orphan `.tmp`).
- Novels: a wedged plugin times out instead of freezing the reader, large responses are capped, HTML is sanitized with an image allowlist, malformed EPUBs no longer crash, and large archives stop exhausting memory.
- Telegram: pages are only read inside their own chapter folder, concurrent downloads are cancelled correctly, and cloud restore pages with cancellation.
- New indices on `chapters(date_fetch)`, `read`, `bookmarks` and `merge_group(content_type)` speed up Updates and search.

### ✨ Features
- Light novels can be searched and linked on AniList, MAL, Kitsu, Shikimori and Bangumi; the media type (manga/novel/anime) is stored on the track.
- **Telegram Drive**: use the configured chat as file storage — upload backups, list, download and delete under Settings > Telegram Drive.
- Direct search in the Browse Sources tab.
- Yōkai-style library layout (dense grid, 2:3 covers, compact badges), selectable in settings.
- The progress banner no longer covers the end of lists, and the Manga/Anime/Novel switcher collapses with the scroll.

## 0.2.10

🇧🇷 **Português (Brasil)**

### 🛠️ Correções
- Obras mescladas não somem mais: reparo de grupos não apaga grupo válido de 1 membro, capítulos fora do stitch são mantidos e o tipo do grupo vem do banco.
- Busca e dedupe de obras mescladas acontecem por grupo; filtro de tracker não esconde mais o grupo inteiro.
- Backups: restore de categorias antes das obras, poda de backups antigos só após validar e aviso de tracker desconhecido.
- AniList usa o tipo ANIME/MANGA correto no bind/refresh.
- Novels: download atômico em `.tmp` e fila persistente no WorkManager.
- Downloads de mangá limpam diretórios `_tmp` órfãos.
- Migração 15 com índices e queries SQL fora da thread de UI.
- Importação de backup JSON além de ProtoBuf.

### ✨ Novidades
- Tipo de mídia persistido por obra (migração 16): biblioteca e downloads continuam corretos após remover uma extensão.
- Atualizações v2: filtro por fonte, badge NOVO, marcar tudo lido, ação rápida, resumo com botão atualizar, skeleton e estado vazio com ação.
- Solverr: teste de conexão e opt-out por fonte.
- Biblioteca em lista única e agrupamento dinâmico.
- APK arm64 ~61 MB (módulos PaddleOCR/DBNet removidos).

---

🇺🇸 **English**

### 🛠️ Fixes
- Merged series no longer disappear: repair keeps valid one-member groups, chapters outside the stitch are kept, and the group type comes from the database.
- Search/dedupe now run per group; tracker filters no longer hide the whole group.
- Backups: categories restore before entries, old backups are pruned only after validation, unknown trackers are reported.
- AniList uses the correct ANIME/MANGA type on bind/refresh.
- Novels: atomic `.tmp` downloads and a persistent WorkManager queue.
- Manga downloads clean orphan `_tmp` directories.
- Migration 15 adds hot-path indices and SQL flows leave the UI thread.
- JSON backup import in addition to ProtoBuf.

### ✨ Features
- Per-entry media type persistence (migration 16): library and downloads stay correct after an extension is removed.
- Updates v2: source filter, NEW badge, mark all read, quick action, summary with refresh, skeleton and empty-state action.
- Solverr: connection test and per-source opt-out.
- Single-list library and dynamic grouping.
- arm64 APK ~61 MB (PaddleOCR/DBNet modules removed).

## 0.2.9

🇧🇷 **Português (Brasil)**

### ✨ Novidades
- Bypass Cloudflare via Solverr/Byparr/FlareSolverr (configurável em Avançado → Rede).
- Tela de erros de atualização com repetição individual.
- Abertura automática de webtoons/manhwas no leitor vertical.
- Categorias ocultas, biblioteca em lista única e agrupamento dinâmico por fonte, autor, status ou tag.
- Banner de progresso para atualização, sincronização e backup.
- Sugestões de outras fontes e perfil de gosto nas recomendações.
- Buscas salvas como chips na tela da fonte.
- Edição de informações da obra e preenchimento do título pelo tracker.

---

🇺🇸 **English**

### ✨ Features
- Cloudflare bypass through Solverr/Byparr/FlareSolverr (Advanced → Network).
- Update errors screen with per-entry retry.
- Automatic webtoon/manhwa vertical reader.
- Hidden library categories, single-list library and dynamic grouping by source, author, status or tag.
- Progress banner for updates, sync and backup.
- Cross-source suggestions and a taste profile for recommendations.
- Saved searches as chips on the source screen.
- Edit entry information and fill the title from a tracker.

## 0.2.8

🇧🇷 **Português (Brasil)**

### 🛠️ Correções
- Corrigida a falha do Telegram/TDLib que interrompia a descoberta de fontes e deixava a biblioteca vazia; a nuvem Telegram voltou a ser empacotada.
- Corrigido o crash de chave duplicada no Feed quando duas fontes tinham o mesmo nome.
- Grupos de obras mescladas agora são reparados automaticamente antes de montar a biblioteca.
- Notas de versão passam a ser lidas de `CHANGELOG.md` pelo workflow de release.

### ✨ Novidades
- Feed configurável: escolha fontes, Populares, Recentes e buscas salvas, com reordenação.
- Hub de visão geral ao abrir uma fonte, com busca, carrosséis e "Ver mais".
- Sugestões de obras semelhantes na tela de detalhes.
- Identidade Nox aplicada a textos, links e tags da nuvem (com leitura dos dados antigos).

---

🇺🇸 **English**

### 🛠️ Fixes
- Fixed the Telegram/TDLib failure that aborted source discovery and left the library empty; the Telegram cloud is bundled again.
- Fixed the duplicate-key crash in Feed when two sources shared a display name.
- Merged series groups are now repaired before the library snapshot is built.
- Release notes are now read from `CHANGELOG.md` by the release workflow.

### ✨ Features
- Configurable feed: pick sources, Popular, Latest and saved searches, with reordering.
- Source overview hub with search, carousels and "See more".
- Related-series suggestions on the details screen.
- Nox identity applied to copy, links and cloud tags (old cloud data stays readable).

## 0.22.4

🇧🇷 **Português (Brasil)**

### 🛠️ Correções
- Corrigido o proxy do Cast para reiniciar quando o endereço IP ou a porta mudam.
- Corrigido o tratamento de requisições por intervalo: se não for possível localizar o início solicitado, o servidor envia o conteúdo completo.
- Removidos cabeçalhos `Content-Length` duplicados das respostas do proxy.
- Tornada atômica a criação de entradas no cache de tradução e corrigida a remoção dos escopos da obra ao limpar o cache.
- Atualizado o protocolo de segurança do Edge TTS para restaurar a compatibilidade com as vozes neurais na leitura de novels.

---

🇺🇸 **English**

### 🛠️ Fixes
- Fixed the Cast proxy so it restarts when the IP address or port changes.
- Fixed range request handling: if the requested start position cannot be reached, the server sends the full content.
- Removed duplicate `Content-Length` headers from proxy responses.
- Made translation cache entry creation atomic and fixed removal of manga scopes when clearing the cache.
- Updated the Edge TTS security protocol to restore compatibility with neural voices in the novel reader.

---

## 0.22.3

🇧🇷 **Português (Brasil)**

### 🚀 Desempenho e Melhorias
- **Abertura instantânea e foco em celulares mais fracos:** A inicialização do aplicativo, o carregamento das extensões e a indexação de downloads agora rodam em segundo plano sem travar a tela inicial. Capas da biblioteca ganharam decodificação redimensionada (`RGB_565` em aparelhos com pouca RAM) e ordenação otimizada para bibliotecas grandes.
- **Leitor de Light Novels virtualizado e fluido:** Capítulos longos agora são renderizados parágrafo por parágrafo com rolagem infinita contínua, pré-tradução antecipada do próximo capítulo em segundo plano, suporte a imagens ilustradas inline, personalização tipográfica (fontes, margens, espaçamento, texto justificado e rolagem por botões de volume) e preservação de caixas `<...>` em obras LitRPG.

### 🛠️ Correções
- **Light Novels, Tradutor e Narrador (TTS):**
  - **Retomada exata da leitura:** Sair no meio de um capítulo (mesmo com tradução automática ativada) agora restaura exatamente o parágrafo e a posição onde você parou, sem voltar para o início.
  - **Progresso e histórico reais:** Corrigida a marcação automática de capítulos lidos na rolagem infinita, a sincronização com trackers (AniList/MAL), o tempo de leitura nas estatísticas e a limpeza automática de downloads conforme os slots configurados.
  - **Cache de tradução protegido:** Evitado o salvamento de textos não traduzidos em falhas de rede, separado o cache por idioma/motor/glossário e corrigido o corte de frases longas no Groq.
  - **Áudio e extensões JS:** Eliminada a sobreposição de vozes no narrador TTS, aprimorado o suporte a plugins modernos (`async`/`await` nativo no QuickJS) e aplicados os filtros de idioma na Pesquisa Global de Novels.
- **Tradução de Mangás e Webtoons:**
  - **Toque e zoom suaves no leitor:** Toque simples nos balões não abre mais o editor por acidente (mantido no toque longo) e o gesto de pinça ganhou fluidez sem recalcular textos a cada quadro.
  - **Falas curtas e glossário CJK:** Impedido o apagamento indevido de nomes próprios/interjeições curtas, corrigido o casamento de termos do glossário em japonês/coreano/chinês e bloqueado o vazamento de raciocínio interno (`thought`) no Gemini.
  - **Estabilidade em lotes e tiras longas:** Isolado o contexto entre capítulos traduzidos em paralelo, habilitada a tradução em fontes locais (`LocalSource`) e corrigido o consumo de memória/detecção em Webtoons longos e páginas AVIF (`PaddleOCR`, `ML Kit` e `DBNet`).
- **Player de Anime, Downloads e Chromecast:**
  - **Episódios e estabilidade:** Decodificação correta do formato `temporada.milésimos` (ex.: `1.007` → `Ep. 7`) no AniSkip, trackers e player; corrigido o fechamento inesperado no seletor de episódios e reduzida a escrita excessiva no banco durante a reprodução.
  - **Downloads FFmpeg e Cast:** Cancelamento individual por episódio sem interromper outros downloads ativos, seleção da variante correta em streams HLS multi-resolução e suporte aprimorado a playlists HLS (`fMP4`/redirecionamentos) no Chromecast.
- **Nuvem Telegram, Perfil, Mesclagem e Segurança:**
  - **Nuvem Telegram:** Sincronização resiliente do índice em novas instalações (com backup automático no `.tachibk`), distinção entre Mangás e Novels na nuvem e verificação completa de integridade antes de remover arquivos locais.
  - **Perfil e Conquistas:** Corrigida a contabilização de biblioteca, leitura e downloads nas **30 conquistas de Light Novel**, além do armazenamento otimizado de avatares e banners animados.
  - **Mesclagem de Obras e Extensões:** Unificação precisa de episódios e especiais entre fontes mescladas, sem duplicatas na aba de Atualizações, e avisos claros para extensões Torrent.
  - **Segurança e Privacidade:** Servidor local do Chromecast protegido por sessão na rede local, chaves de API e tokens marcados como dados sensíveis nos backups (com isolamento entre provedores Gemini e Groq) e compatibilidade reforçada de serviços em segundo plano no Android 14–16.

---

🇺🇸 **English**

### 🚀 Performance & Improvements
- **Faster Cold Start & Low-End Device Optimization:** App startup, extension loading, and download cache indexing now run asynchronously off the main thread. Library covers use downsampled decoding (`RGB_565` on low-RAM devices) with cached sorting keys for large libraries.
- **Virtualized Light Novel Reader:** Long chapters now render paragraph-by-paragraph with seamless infinite scroll, background lookahead translation for upcoming chapters, inline illustration rendering, typography controls (fonts, margins, spacing, justified alignment, and volume-key scrolling), and preserved `<...>` system boxes in LitRPG titles.

### 🛠️ Fixes
- **Light Novels, Translator & Narrator (TTS):**
  - **Exact Mid-Chapter Scroll Restore:** Leaving a chapter mid-read (including with auto-translation enabled) now restores the exact paragraph and scroll offset instead of resetting to the top.
  - **Accurate Progress & History:** Fixed read-status tracking across infinite scroll, tracker syncing (AniList/MAL), reading duration stats, and `removeAfterReadSlots` cleanup.
  - **Protected Translation Cache:** Prevented caching untranslated fallbacks on network errors, scoped caches by target language/engine/glossary, and fixed Groq chunk truncation.
  - **TTS & JS Plugins:** Fixed overlapping narrator voices, improved native `async`/`await` support in QuickJS novel plugins, and respected language filters in Global Novel Search.
- **Manga & Webtoon Translation:**
  - **Smooth Reader Touch & Zoom:** Single taps on speech bubbles now pass through for page navigation (long-press to edit), and pinch-to-zoom scales smoothly without per-frame text re-layout.
  - **Short Dialogues & CJK Glossary:** Prevented short proper nouns/interjections from being blanked out, fixed CJK particle matching in glossary terms, and blocked Gemini internal `thought` leakage.
  - **Batch & Long-Strip Stability:** Isolated context across parallel chapter jobs, enabled `LocalSource` translation, and fixed memory spikes and tall-strip detection on AVIF/Webtoon pages (`PaddleOCR`, `ML Kit`, and `DBNet`).
- **Anime Player, Downloads & Chromecast:**
  - **Episode Formatting & Stability:** Applied `season.thousandths` decoding (`1.007` → `Ep. 7`) to AniSkip, trackers, and player UI; fixed the episode list dialog crash; and throttled playback database writes.
  - **FFmpeg Downloads & Cast:** Scoped download cancellation per session, prevented downloading all HLS quality variants at once, and improved HLS (`fMP4`/redirect) handling on Chromecast.
- **Telegram Cloud, Profile, Merging & Security:**
  - **Telegram Cloud:** Added resilient cloud index recovery on fresh installs (plus `.tachibk` backup support), separated Manga vs. Novel cloud entries, and verified remote uploads before deleting local files.
  - **Profile & Achievements:** Fixed library, read, and download counters across all **30 Light Novel achievements**, and moved large profile banners/avatars out of `SharedPreferences`.
  - **Series Merging & Extensions:** Improved episode matching across merged sources without duplicate Update entries, and added clear indicators for Torrent extensions.
  - **Security & Privacy:** Secured the local Chromecast proxy with session tokens, excluded sensitive API keys/tokens from public backups (preventing Gemini/Groq key cross-contamination), and hardened Android 14–16 foreground service timeouts.

## 0.22.2

🇧🇷 **Português (Brasil)**

### 🚀 Melhorias
- **Suporte ao formato `index.pb` do Aniyomi:** Adicionada compatibilidade completa com repositórios de extensões de anime em Protobuf no esquema do Aniyomi (incluindo campo `isTorrent`, mensagens de fonte, valores padrão proto3 e listas externas via `extensionListUrl`), mantendo a compatibilidade com repositórios do Mihon.
- **Lista de extensões mais limpa:** Removido o rótulo `Private` do subtítulo das extensões instaladas.

### 🛠️ Correções
- **Instalação e carregamento de extensões de anime:**
  - A instalação privada agora carrega e registra a extensão de forma síncrona antes de concluir a etapa na interface, evitando o problema de girar e voltar para o botão de download sem instalar (e exibindo erro caso o carregamento falhe).
  - Corrigida a classificação de conteúdo (`tachiyomix.contentWarning`), que tratava extensões seguras (`SAFE = 1`) como NSFW quando a opção de conteúdo adulto estava desativada, além de passar a ler a preferência dinamicamente.
  - Garantida a marcação somente leitura após o fechamento dos arquivos `.ext` (compatibilidade com Android 14+), detecção de extensões de anime pelos metadados do manifesto e separação dos filtros de broadcast do sistema e internos.
- **Fim do loop falso de atualizações:** Adicionada verificação em `ExtensionManager` e `ExtensionApi` para evitar falsos avisos de atualização quando o `index.pb` do repositório usa `versionCode` composto (`extensionLib * 100000 + code`) para o mesmo `versionName` do APK instalado.

---

🇺🇸 **English**

### 🚀 Improvements
- **Aniyomi `index.pb` Protobuf Support:** Added full support for anime extension repositories using Aniyomi's Protobuf schema (including the `isTorrent` field offset, source notices, proto3 defaults, and `extensionListUrl` lists) alongside Mihon repositories.
- **Cleaner Extension List:** Removed the `Private` label from the subtitle of installed extensions.

### 🛠️ Fixes
- **Anime Extension Installation & Loading:**
  - Private extension installation now loads and registers the extension synchronously before reporting completion, fixing the loop where the spinner reverted back to the download button without installing (and surfacing errors if loading fails).
  - Fixed `tachiyomix.contentWarning` handling so safe extensions (`SAFE = 1`) are no longer misclassified as NSFW when NSFW sources are disabled, and switched the preference check to read dynamically.
  - Applied read-only permissions after closing copied `.ext` streams (for Android 14+ dynamic code loading), added anime metadata detection, and split system vs. internal broadcast receiver filters.
- **No More False Update Loops:** Added composite `versionCode` comparison (`extensionLib * 100000 + code` matching the installed `versionName`) across extension lists and background update checks to prevent perpetual update prompts caused by mismatched repository indexes.

## 0.22.1

🇧🇷 **Português (Brasil)**

### ✨ Novidades
- **Integração com Groq no lugar do OpenRouter:** Suporte completo à API do **Groq** para tradução de quadrinhos, novels e glossário por IA, com seletor ao vivo de modelos (destaque para modelos gratuitos e recomendados).
- **Seletor de modelos do Gemini ao vivo:** Novo diálogo para consultar e selecionar diretamente os modelos ativos da sua chave Gemini, já atualizado com `gemini-3.8-flash`, `gemini-3.5-flash-lite`, `gemini-3.1-flash-lite`, `gemini-3.6-flash`, `gemini-4-hydrogen` e `gemini-3.1-pro-preview`.
- **Progresso detalhado na notificação de tradução:** A notificação passa a atualizar em tempo real com a contagem de lotes e páginas concluídas (`Traduzindo textos: X/Y lotes (A/B págs)`) em vez de parecer parada até o fim do capítulo.

### 🚀 Melhorias
- **Gemini muito mais rápido:**
  - Controle inteligente de raciocínio (`thinkingConfig`): aplica nível `"minimal"` nos modelos `3.5-flash-lite` / `3.1-flash-lite` / `3.6-flash` e `"low"` em `3.8-flash` / `gemini-4-*` / `-pro`, além de filtrar partes internas de raciocínio (`thought`).
  - Lotes maiores e paralelos em quadrinhos (até **16 páginas / 75 balões** por lote, com **2 lotes simultâneos**) e até **3 chunks paralelos** em novels.
  - Prompt enxuto sem dupla passagem desnecessária e resposta estruturada em JSON (`application/json`).
- **Streaming SSE no Gemini:** Tradução de quadrinhos, novels e geração de glossário passam a usar streaming (`streamGenerateContent?alt=sse`) com fallback automático caso o modelo não suporte.
- **Encaixe de texto e contraste em balões/webtoons:** Melhor aproveitamento do espaço interno nos balões sem alterar layouts normais e contraste aprimorado na reconstrução de fundo por IA (`AOT-GAN`).
- **Pipeline simplificada:** Removida a opção experimental de envio de recortes visuais de balões (*AI Vision bubble montage*), mantendo o fluxo mais leve e focado nos seletores de modelo.

### 🛠️ Correções
- **Fim dos timeouts no Gemini:** Removido o limite global de 2 minutos que interrompia capítulos longos, ajustados os timeouts dedicados de rede (leitura de até 5 min) inclusive no tradutor de novels, e adicionada retentativa automática em falhas transitórias (`408`, timeouts e quedas de socket).
- **Notificações e UI de episódios de anime:** Corrigida a decodificação de episódios no formato `temporada.milésimos` que apareciam como milhares (ex.: `1.007` → `7`, `2.018` → `18 (S2)`) nas notificações, atualizações, histórico e player.
- **Balões complexos e OCR em webtoons:** Corrigida a amostragem de cor em balões pontiagudos/de grito, a separação de balões duplos desalinhados e o escalonamento de área do PaddleOCR em páginas longas.
- **Estabilidade do Groq:** Corrigido mapeamento de blocos não cacheados, sanitização de chaves/respostas, preferência duplicada, diagnóstico de erros e saída JSON estruturada.

---

🇺🇸 **English**

### ✨ New
- **Groq Integration Replacing OpenRouter:** Full **Groq** API support across comic translation, light novels, and AI glossary generation, featuring a live model picker with free-tier and recommended badges.
- **Live Gemini Model Picker:** New in-app browser to fetch and pick active models directly from your Gemini API key, updated with `gemini-3.8-flash`, `gemini-3.5-flash-lite`, `gemini-3.1-flash-lite`, `gemini-3.6-flash`, `gemini-4-hydrogen`, and `gemini-3.1-pro-preview`.
- **Live Batch & Page Progress Notifications:** Translation notifications now update in real time with completed batches and pages (`Translating text: X/Y batches (A/B pages)`) instead of appearing stuck until the chapter finishes.

### 🚀 Improvements
- **Much Faster Gemini Latency:**
  - Model-aware `thinkingConfig`: sets `"minimal"` on `3.5-flash-lite` / `3.1-flash-lite` / `3.6-flash` and `"low"` on `3.8-flash` / `gemini-4-*` / `-pro`, while filtering out internal `thought` parts.
  - Larger parallel batches for comics (up to **16 pages / 75 blocks**, **2 concurrent batches**) and up to **3 concurrent chunks** for novels.
  - Streamlined prompt without slow double-pass revision and enforced structured JSON mode (`application/json`).
- **Gemini SSE Streaming:** Comic, novel, and AI glossary requests now stream over SSE (`streamGenerateContent?alt=sse`) with automatic fallback to standard endpoints when needed.
- **Speech Bubble Fit & AOT Contrast:** Better text fitting inside bubbles without altering normal layouts, plus improved contrast on masked pixels in `AOT-GAN` neural background removal.
- **Streamlined Pipeline:** Removed the experimental AI Vision bubble montage feature while keeping the dedicated Gemini and Groq model pickers.

### 🛠️ Fixes
- **Eliminated Gemini Timeouts:** Removed the inherited 2-minute global call timeout, configured dedicated network timeouts (up to 5 min read timeout) including in `NovelTranslator`, and added automatic retries on transient IO errors (`408`, socket resets, and timeouts).
- **Anime Episode Numbers in Notifications & UI:** Fixed `season.thousandths` episode encoding displaying as thousands (e.g. `1.007` → `7`, `2.018` → `18 (S2)`) across notifications, updates, history, and player.
- **Complex Balloons & Webtoon OCR:** Fixed background sampling on spiky shout balloons, staggered double-lobe grouping, and PaddleOCR area scaling on tall webtoon strips.
- **Groq Stability:** Fixed uncached block mapping, key/response sanitization, duplicate settings entries, error diagnostics, and strict JSON output parsing.

## 0.22.0

🇧🇷 **Português (Brasil)**

### ✨ Novidades
- **Modelos gratuitos do OpenRouter ao vivo:** Seletor em tempo real direto no campo **Modelo de LLM** (botão **Grátis**, em Quadrinhos e Novels), com padrão atualizado para `openrouter/free`.
- **Visão de balões para IA:** Opção para Gemini e OpenRouter enviarem recortes dos balões junto ao texto para melhorar o contexto e o encaixe das falas, com fallback automático para modo texto.
- **Retentativa na Pesquisa Global:** Toque no card de erro (ou busque novamente) para reprocessar só as extensões que falharam, mantendo os resultados já carregados.

### 🚀 Melhorias
- **Detecção e OCR em Webtoons:** Análise fatiada para páginas longas, agrupamento de linhas mais preciso, melhor leitura de balões verticais e prompt refinado.
- **Tradutor DeepL:** Contexto contínuo dos diálogos anteriores sem custo extra de caracteres, tom mais natural (`prefer_less`, inclusive em `PT-BR`), preservação de formatação em novels e proteção contra cache de marcas d'água.
- **Pesquisa Global mais resiliente:** Retentativa automática em falhas passageiras (rede, `408`/`429`/`5xx` e Cloudflare) sem encerrar extensões lentas antes da hora.

### 🛠️ Correções
- **Pesquisa Global:** Eliminado o carregamento infinito causado por perda de atualizações concorrentes e o travamento entre buscas seguidas por esgotamento do pool de threads.
- **Balões e edição manual:** Melhor separação de balões duplos, contenção de texto em margens brancas, ancoragem correta da limpeza e preservação de ajustes manuais.
- **Estabilidade:** Correção de leitura simultânea em arquivos compactados, estabilidade no fim de capítulo (Visão/AOT) e novos testes unitários.

---

🇺🇸 **English**

### ✨ New
- **Live OpenRouter Free Models:** Real-time free model picker directly inside the **LLM Model** dialog (**Free** button, for Comics and Novels), with `openrouter/free` as the new default.
- **AI Balloon Vision Context:** Opt-in support for Gemini and OpenRouter to inspect balloon crops alongside text for better speaker context and spatial fit, with automatic text-only fallback.
- **Global Search Retry:** Tap any failed source card (or re-submit the query) to retry only failed sources while keeping loaded results.

### 🚀 Improvements
- **Webtoon Detection & OCR:** Overlapping strip analysis for tall pages, cleaner line clustering, improved vertical balloon handling, and refined translation prompts.
- **DeepL Translation:** Sliding context window with zero extra billed characters, more natural dialogue tone (`prefer_less`, including `PT-BR`), preserved formatting for novels, and watermark cache protection.
- **More Resilient Global Search:** Automatic background retries on transient errors (network drops, `408`/`429`/`5xx`, and Cloudflare contention) without cutting off slow extensions prematurely.

### 🛠️ Fixes
- **Global Search:** Fixed infinite loading from concurrent lost updates and repeat-search stalls caused by thread-pool exhaustion.
- **Balloons & Manual Edits:** Better double-balloon splitting, gutter containment for oval layouts, anchored cleanup regions, and protection against overriding manual edits.
- **Stability:** Fixed concurrent archive stream reads, end-of-chapter Vision/AOT stability, and expanded unit test coverage.

## 0.21.8

🇧🇷 **Português (Brasil)**

### 🛠️ Correções Finais de Mesclagem, Trackers, Tradução e Identidade
- **Mesclagem na Biblioteca, Atualizações, Histórico e Migração:**
  - **Atualização da Biblioteca (`LibraryUpdateJob`):** Passa a atualizar também as demais fontes vinculadas aos grupos mesclados e reconciliar corretamente os capítulos após a busca.
  - **Aba de Atualizações (`UpdatesViewModel` / `UpdatesTab`):** Ações de marcar como lido e favoritar agora se aplicam aos capítulos equivalentes do grupo mesclado; downloads e cancelamentos passam a responder em tempo real também para animes e novels, e a abertura de itens ocorre fora da thread principal.
  - **Histórico (`HistoryViewModel`) e Migração (`MigrateMangaUseCase`):** O botão de continuar leitura no histórico agora resolve o próximo item em grupos mesclados, e a migração de séries preserva/atualiza corretamente os vínculos de mesclagem.
- **Sincronização de Trackers e Leitor de Novels:**
  - **Trackers Unificados:** Filtro de trackers na biblioteca (`LibraryViewModel`) e envio automático de progresso em lote, leitor de mangá, leitor de novel e player (`MangaViewModel`, `ReaderViewModel`, `NovelReaderActivity` e `PlayerViewModel`) passam a considerar todos os trackers vinculados aos membros do grupo mesclado.
  - **Leitor de Light Novels (`NovelReaderActivity`):** Adicionado suporte a download antecipado (download-ahead), verificação de conquistas e remoção pós-leitura respeitando a fonte de origem no grupo mesclado.
- **Tradução, Identidade Visual e Estabilidade:**
  - **Tradução (`TranslationNetworkHelper` / tradutores / `Inpainter`):** Retry com intervalo de espera interrompido imediatamente ao cancelar a requisição, inicialização sob demanda do cliente HTTP/backend e ajuste de margem na região de layout (`TranslationGeometry`).
  - **Identidade do Yomotsu:** Padronização dos identificadores de backup, notificações, canais e arquivo de logs (`yomotsu_crash_logs.txt`) para o Yomotsu.
  - **Qualidade e CI:** Todos os testes unitários do módulo `:app` corrigidos e reativados no pipeline de validação contínua.

---

🇺🇸 **English**

### 🛠️ Final Fixes for Series Merging, Trackers, Translation & Branding
- **Merging in Library, Updates, History & Migration:**
  - **Library Updates (`LibraryUpdateJob`):** Now updates all member sources in merged groups and reconciles chapters after fetching.
  - **Updates Tab (`UpdatesViewModel` / `UpdatesTab`):** Mark-as-read and bookmark actions expand across equivalent merged units; anime and novel download states/actions update reactively, and opening entries runs off the main thread.
  - **History (`HistoryViewModel`) & Migration (`MigrateMangaUseCase`):** History resume/next-chapter playback resolves across merged groups, and migrating entries properly preserves/updates merge memberships.
- **Unified Tracker Sync & Novel Reader:**
  - **Merged Tracking:** Library tracking filters (`LibraryViewModel`) and automatic progress sync (`MangaViewModel`, `ReaderViewModel`, `NovelReaderActivity`, and `PlayerViewModel`) now account for trackers across all members of a merged group.
  - **Light Novel Reader (`NovelReaderActivity`):** Added merged-group-aware download-ahead, achievement checks, and delete-after-read handling.
- **Translation, Branding & Stability:**
  - **Translation (`TranslationNetworkHelper` / translators / `Inpainter`):** Retry backoff now exits promptly when requests are canceled, HTTP clients and native backends initialize lazily, and layout region geometry was refined (`TranslationGeometry`).
  - **Yomotsu Branding:** Standardized remaining backup, notification, channel, and crash log (`yomotsu_crash_logs.txt`) identifiers to Yomotsu.
  - **Quality & CI:** Fixed and re-enabled the full `:app` unit test suite in CI.

## 0.21.7

🇧🇷 **Português (Brasil)**

### 🛠️ Correções e Estabilidade na Mesclagem de Séries (Mangá, Novel e Anime)
- **Gerenciamento de Grupos e Remoção Segura:**
  - Adicionada a opção de remover o grupo mesclado completo no diálogo de exclusão, garantindo limpeza correta de vínculos, capas e downloads.
  - Corrigida a exibição e recomposição do estado de prioridade personalizada de fontes (`ManageMergeSourcesDialog`) e o ranking por tipo de conteúdo (`MangaGroupStitcher` / `EntryMergeManager`).
  - Melhorada a resposta de atualização em lote das fontes do grupo (`fetchAllFromSource` em I/O) e o acompanhamento de trackers, scanlators e marcação de capítulos lidos conforme a fonte selecionada.
- **Leitor, Light Novel, EPUB e Player de Anime:**
  - **Download Antecipado no Leitor e Player:** `ReaderViewModel` (`downloadNextChapters`) e `PlayerViewModel` (`downloadNextEpisodes`) agora filtram corretamente itens lidos/duplicados/em fila/baixados em grupos mesclados e enfileiram cada item na sua fonte de origem.
  - **Light Novels e EPUB:** Corrigida a resolução de fonte e obra por capítulo na tradução do leitor de novels (`NovelReaderActivity`) e na exportação EPUB (`NovelEpubExporter`).
  - **Player de Anime (`PlayerViewModel`):** Preservada a obra âncora durante a reprodução de playlists mescladas, garantindo carregamento de hosters, AniSkip e sincronização de trackers com fallback para os membros do grupo.
- **Biblioteca e Backup:**
  - Corrigidos os contadores e badges em grupos mesclados, o atalho "Continuar lendo" por fonte de origem e as ações em lote na seleção da biblioteca (marcar como lido, baixar e remover).
  - **Backup e Restauração:** `BackupCreator` agora exporta grupos de todos os tipos de conteúdo (mangá, anime e novel), e `BackupRestorer` invalida corretamente o `AnimeDownloadCache`, registra eventuais falhas de restauração de grupos e reconcilia capítulos mesclados automaticamente após restaurar.

---

🇺🇸 **English**

### 🛠️ Series Merging Fixes & Stability (Manga, Light Novel & Anime)
- **Group Management & Safe Removal:**
  - Added a whole-group confirmation option to the removal dialog, ensuring proper cleanup of merge links, covers, and downloads.
  - Fixed source-priority override state and recomposition keys (`ManageMergeSourcesDialog`) as well as content-type-scoped ranking (`MangaGroupStitcher` / `EntryMergeManager`).
  - Moved batch `fetchAllFromSource` updates to `withIOContext` and aligned tracker, scanlator, and mark-chapters-read observers with the selected merge source.
- **Reader, Light Novel, EPUB & Anime Player:**
  - **Read-Ahead / Download-Ahead:** `ReaderViewModel` (`downloadNextChapters`) and `PlayerViewModel` (`downloadNextEpisodes`) now properly filter read, duplicate, queued, and downloaded items across merged groups and enqueue downloads per member source.
  - **Light Novels & EPUB:** Fixed per-chapter `Manga` and `NovelSourceWrapper` resolution in `NovelReaderActivity` translation and `NovelEpubExporter`.
  - **Anime Player (`PlayerViewModel`):** Preserved the anchor anime across playback transitions in merged playlists while resolving episode hosters, AniSkip, and tracker sync with group member fallbacks.
- **Library & Backup:**
  - Fixed merged group badge counts, per-chapter source resolution in "Continue Reading", and group expansion/deduplication for bulk library selection actions (mark read, download, remove).
  - **Backup & Restore:** `BackupCreator` now exports merge groups across all content types (manga, anime, and novel), while `BackupRestorer` invalidates `AnimeDownloadCache`, logs unresolved/failed merge groups, and runs `ReconcileMergedChapters` after restoring groups.

## 0.21.6

🇧🇷 **Português (Brasil)**

### ✨ Evolução Completa da Mesclagem de Séries (Mangá, Novel e Anime)
- **Transição Contínua entre Fontes na Leitura e Reprodução:**
  - **Leitor de Mangá (`MergedChapterLoader`):** Conectado o carregamento dinâmico por fonte em grupos mesclados, permitindo avançar ou retroceder capítulos continuamente mesmo quando o capítulo seguinte pertence a outra extensão/fonte.
  - **Leitor de Light Novel & Player de Anime:** O scroll infinito de Novels e a playlist do Player de Animes agora carregam a lista unificada do grupo mesclado, trocando automaticamente para a fonte correspondente de cada capítulo/episódio.
- **Sincronização Inteligente entre Fontes do Grupo:**
  - **Progresso de Leitura e Favoritos Unificados:** Ler ou marcar um capítulo/episódio como lido ou favoritado (bookmark) propaga e reflete o estado automaticamente entre cópias equivalentes do mesmo capítulo nas demais fontes do grupo (`GroupMarks` / `expandToUnits`).
  - **Categorias e Filtros Sincronizados:** Alterar categorias, ordenação ou filtros de capítulos de uma obra mesclada mantém todos os membros do grupo alinhados (`MangaGroupCategories` e `MangaChapterSettings`).
  - **Botão "Continuar Lendo" na Biblioteca:** O atalho rápido nos cards da Biblioteca agora consulta a lista unificada do grupo mesclado.
- **Backup e Restauração de Grupos Mesclados:**
  - Os arquivos de backup (`.tachibk`) agora salvam e restauram automaticamente todos os grupos mesclados, preservando a ordem de prioridade das fontes configurada pelo usuário (`BackupMergeGroup`).

### 🛠️ Correções de Bugs & Biblioteca
- **Downloads, Exclusões, Qualidades e Tradução por Fonte Membro:**
  - Corrigido o gerenciamento de capítulos em obras mescladas no `MangaViewModel`: downloads, exclusão de arquivos, seletor de qualidade de vídeo em animes (`ShowQualities`), tradução de capítulos e *pull-to-refresh* agora operam diretamente na fonte dona de cada capítulo/episódio.
- **Contadores e Badges em Tempo Real na Biblioteca:**
  - Os cards de obras mescladas na Biblioteca agora agregam corretamente o total de capítulos não lidos, baixados, categorias e histórico entre as fontes do grupo.
  - Adicionada escuta reativa ao `AnimeDownloadCache` na Biblioteca para atualizar o selo (badge) de episódios baixados instantaneamente após concluir ou remover downloads.
- **Limpeza de Resquícios Legados:**
  - Removido recurso órfão de splash legado e padronizados os templates do repositório para a identidade oficial do Yomotsu (`app.yomotsu`).

---

🇺🇸 **English**

### ✨ Full Series Merging Evolution (Manga, Light Novel & Anime)
- **Seamless Cross-Source Reading & Playback:**
  - **Manga Reader (`MergedChapterLoader`):** Wired per-member source loading so transitioning to the next or previous chapter works seamlessly across different sources in a merged group.
  - **Light Novel Reader & Anime Player:** Infinite scroll in `NovelReaderActivity` and the playlist in `PlayerViewModel` now load the unified merged chapter/episode list and resolve each item's source automatically.
- **Smart Group Synchronization:**
  - **Unified Read & Bookmark Status:** Reading or bookmarking a chapter/episode automatically syncs across equivalent stitched copies from other sources in the merge group (`GroupMarks` / `expandToUnits`).
  - **Synced Categories & Chapter Filters:** Updating categories, sorting, or chapter filters on a merged entry keeps all group members synchronized (`MangaGroupCategories` & `MangaChapterSettings`).
  - **Library "Continue Reading" Shortcut:** The quick-resume button on Library cards now resolves the next unread chapter/episode from the unified merge group.
- **Backup & Restore Support for Merge Groups:**
  - `.tachibk` backups now export and restore merged series groups along with their custom source priority order (`BackupMergeGroup`).

### 🛠️ Bug Fixes & Library Improvements
- **Per-Source Downloads, Deletions, Video Qualities & Translations:**
  - Fixed `MangaViewModel` actions on merged entries so downloading, deleting files, selecting anime video qualities (`ShowQualities`), translating chapters, and pull-to-refresh target the exact member source that owns each chapter/episode.
- **Real-Time Library Badges & Aggregated Counts:**
  - Merged cards in the Library now aggregate unread counts, download counts, categories, and timestamps across all group members.
  - Subscribed `LibraryViewModel` to `AnimeDownloadCache.changes` so anime download badges update immediately when episodes are downloaded or deleted.
- **Legacy Cleanup:**
  - Removed unused legacy splash drawable and updated repository issue templates to Yomotsu (`app.yomotsu`).

## 0.21.5

🇧🇷 **Português (Brasil)**

⚠️ **AVISO IMPORTANTE — MIGRAÇÃO PARA O NOVO YOMOTSU (LEIA ANTES DE INSTALAR):**
Como esta versão migra oficialmente para o identificador definitivo **`app.yomotsu`**, o Android a reconhece como um aplicativo novo e independente. Para manter todos os seus mangás, animes, light novels e conquistas do Perfil Yomotsu 100% intactos, siga estes 4 passos simples:
1. **Crie um Backup no App Atual:** No seu Yomotsu atual, vá em *Mais > Dados e Armazenamento > Criar Backup* e salve o arquivo gerado em uma pasta segura (ex.: pasta Downloads ou Google Drive).
2. **Instale o Yomotsu v0.21.5:** Baixe o arquivo `Yomotsu-0.21.5.apk` desta Release e realize a instalação no seu aparelho.
3. **Restaure seus Dados:** Abra o novo Yomotsu v0.21.5, vá em *Mais > Dados e Armazenamento > Restaurar Backup* e selecione o arquivo salvo no passo 1. Toda a sua biblioteca, histórico de leitura/reprodução e configurações serão restaurados instantaneamente!
4. **Desinstale a Versão Antiga:** Após conferir que sua biblioteca está restaurada com sucesso, você já pode desinstalar o aplicativo antigo para liberar espaço na memória do celular.

---

### 🚀 Otimizações de Desempenho
- **Fim do Engasgo e Travamento na Inicialização:**
  - **Indexação Diferida de Armazenamento:** Adiado de forma não-bloqueante o escaneamento pesado inicial dos discos em `DownloadCache` e `AnimeDownloadCache` durante a abertura a frio do aplicativo. A interface agora carrega de forma instantânea, permitindo interação imediata sem congelamentos.
  - **Cálculo Sob Demanda na Biblioteca:** A checagem de contagem de downloads de mídias no `LibraryViewModel` agora ocorre exclusivamente se selos de download ou filtros ativos exigirem esse dado, eliminando centenas de chamadas desnecessárias a disco no primeiro segundo de uso.

### ✨ Identidade Própria & Novo Application ID
- **Migração Oficial para `app.yomotsu`:**
  - O aplicativo agora adota oficialmente o identificador definitivo `app.yomotsu` no Android, separando-se completamente de pacotes legados e permitindo coexistência limpa e isolada no sistema.
- **Deep Links Nativos do Ecossistema:**
  - Suporte completo aos esquemas de deep link `yomotsu://` e `yomotsu://extension-store` para importação direta de repositórios e repositórios de extensões com um único toque, mantendo compatibilidade com links antigos.
  - Autenticação e redirecionamentos externos atualizados para esquemas nativos `app.yomotsu://`.
- **Limpeza Visual e Rastreamento:**
  - Atualizados os User-Agents dos 9 rastreadores integrados (AniList, Shikimori, Bangumi, Kitsu, Comick, Kavita, Komga, MangaBaka, MangaUpdates) para a assinatura oficial do Yomotsu.
  - Telas de suporte, doações e créditos em *Configurações > Sobre* limpas e alinhadas 100% à identidade do Yomotsu.

### 🛠️ Correções no Sistema de Notificações
- **Silhueta Vetorial Nativa do Yomotsu nas Notificações:**
  - Adicionado o vetor oficial [`ic_yomotsu.xml`](file:///home/antigravity/kiritsuguxs/yomotsu/app/src/main/res/drawable/ic_yomotsu.xml) em alta resolução e fundo 100% transparente com a silhueta do Torii Gate + Livro.
  - Corrigido o bug onde notificações de restauração, backup e atualizações exibiam círculos sólidos ou formas opacas em sistemas Xiaomi (HyperOS / MIUI) e Android 13+.
- **Camada Monocromática e Ícone Adaptativo Transparentes:**
  - A camada `<monochrome>` de todos os ícones adaptativos do aplicativo (`ic_launcher.xml` e `ic_launcher_round.xml`) agora aponta diretamente para o vetor oficial do Yomotsu.
  - Convertidas todas as densidades de `ic_launcher_foreground.png` para utilizarem canal alfa transparente real, corrigindo de vez o ícone de aplicativo nos cabeçalhos de grupos de notificações.

---

🇺🇸 **English**

> [!IMPORTANT]
> **IMPORTANT NOTICE — MIGRATION TO NEW YOMOTSU (READ BEFORE INSTALLING):**
> Because this release officially transitions to the standalone package ID **`app.yomotsu`**, Android recognizes it as a new, standalone application. To preserve all your manga, anime, light novels, and Yomotsu Profile achievements 100% intact, follow these 4 simple steps:
> 1. **Create a Backup in Current App:** In your current Yomotsu app, navigate to *More > Data and storage > Create backup* and save the generated backup file safely (e.g. Downloads folder or Google Drive).
> 2. **Install Yomotsu v0.21.5:** Download and install `Yomotsu-0.21.5.apk` from this official Release page.
> 3. **Restore Your Data:** Open the new Yomotsu v0.21.5, go to *More > Data and storage > Restore backup*, and pick the file created in Step 1. All your library, progress, and settings will be restored instantly!
> 4. **Uninstall the Old Version:** After verifying that your library is restored, you can safely uninstall the previous app to free up device storage.

---

### 🚀 Performance Boost & Instant Startup
- **Eliminated Cold-Start Lag & UI Freezing:**
  - **Deferred Disk Indexing:** Postponed heavy initial storage scanning in `DownloadCache` and `AnimeDownloadCache` on cold app launch by 2.5 seconds, ensuring the Compose UI renders immediately with instant touch responsiveness.
  - **On-Demand Library Calculations:** Optimized `LibraryViewModel` favorites flow to only query media download counts if active filters or cover badges explicitly require them, saving hundreds of redundant I/O disk queries during launch.

### ✨ New Identity & Official Application ID
- **Transition to `app.yomotsu`:**
  - The application officially transitions to the standalone package ID `app.yomotsu`, completely separating it from legacy packages and enabling clean side-by-side installations.
- **Native Ecosystem Deep Links:**
  - Full support for `yomotsu://` and `yomotsu://extension-store` deep link schemes for one-click repository adding, while retaining backward compatibility with legacy intents.
  - Updated tracker callbacks and third-party authentication to `app.yomotsu://`.
- **Branding & Tracker Cleanup:**
  - Standardized User-Agent headers across all 9 built-in tracking services (AniList, Shikimori, Bangumi, Kitsu, Comick, Kavita, Komga, MangaBaka, MangaUpdates) to Yomotsu.
  - Overhauled donation and support strings under *Settings > About* to reflect Yomotsu.

### 🛠️ Notification System Bug Fixes
- **Official Yomotsu Vector Silhouette in Notifications:**
  - Introduced high-resolution vector drawable [`ic_yomotsu.xml`](file:///home/antigravity/kiritsuguxs/yomotsu/app/src/main/res/drawable/ic_yomotsu.xml) with 100% transparent background for clean status bar rendering.
  - Resolved the issue where backup, restore, and library notifications displayed hollow blue disks or solid shapes on Xiaomi (HyperOS / MIUI) and Android 13+ devices.
- **Transparent Adaptive Icon Foreground & Monochrome Layer:**
  - Linked `<monochrome>` in all adaptive launcher icon configurations directly to `@drawable/ic_yomotsu`.
  - Re-encoded all `ic_launcher_foreground.png` densities with true alpha transparency, permanently fixing app header icons in grouped notification cards.

---

## 0.21.4-Y12

🇧🇷 **Português (Brasil)**

⚠️ **AVISO IMPORTANTE (USUÁRIOS NA Y10 E Y11):**
Como o conserto do atualizador está embutido **no código da versão Y12**, quem está na Y10 ou Y11 e tiver o download interrompido por timeout (aos 75%) ou o botão resetando deve **baixar e instalar o APK da Y12 manualmente** pelo link desta Release. A partir da Y12 instalada, o atualizador interno volta a funcionar 100% liso!

---

### 🛠️ Correções & Melhorias
- **Correção Crítica no Atualizador Interno do Aplicativo:**
  - **Prevenção de Reset Instantâneo:** Corrigida a condição de corrida no `NewUpdateScreenModel` onde emissões preliminares do WorkManager sem URL mapeavam indevidamente o estado para `Stage.Available`, fazendo o botão de download piscar ou voltar imediatamente para "Atualizar" logo após o clique.
  - **Persistência de Download em Segundo Plano:** Removido o cancelamento forçado do download em `onCleared()` ao navegar para fora da tela de atualização ou alternar de aplicativo, permitindo que a atualização continue baixando normalmente em segundo plano via serviço em primeiro plano com notificação.
  - **Extensão de Timeout para Arquivos Grandes:** Removido o limite rígido de 2 minutos (`callTimeout`) na requisição de download do APK, permitindo que conexões mais lentas ou downloads de pacotes completos sejam concluídos com sucesso e sem interrupção de timeout do OkHttp.
  - **Tratamento Resiliente de Falhas:** O job de atualização agora propaga metadados de saída mesmo em caso de erro, garantindo que falhas sejam exibidas com a opção de tentar novamente em vez de reiniciar silenciosamente.
  - **Compatibilidade Aprimorada de Arquitetura (ABI):** No serviço de consulta de versões (`ReleaseServiceImpl`), adicionada resolução inteligente de fallback para arquiteturas compatíveis (`arm64-v8a`) e variantes universais de APK, assegurando que o link de download direto correto seja sempre selecionado para o dispositivo.

🇺🇸 **English**

> [!IMPORTANT]
> **Important Notice for Users on Y10 or Y11:**
> Since the updater fix is compiled **inside Y12**, users currently on Y10 or Y11 experiencing a 2-minute timeout cut-off or reset when updating inside the app should **download and install the Y12 APK directly from the official GitHub Release page**.
> Once Y12 is installed, all future updates (from Y12 onwards) will download smoothly and seamlessly directly inside the application!

### 🛠️ Bug Fixes & Improvements
- **Critical Fix for In-App Application Updater:**
  - **Prevent Instant Download Reset:** Fixed a race condition in `NewUpdateScreenModel` where initial WorkManager emissions with unpopulated progress metadata prematurely mapped state back to `Stage.Available`, causing the download button to flicker or immediately revert to "Update".
  - **Background Download Persistence:** Removed the aggressive job cancellation in `onCleared()` triggered when navigating away from the update screen or switching apps, ensuring APK downloads continue uninterrupted in the background via foreground notifications.
  - **Extended Timeout for Large APK Downloads:** Removed the hard 2-minute `callTimeout` cutoff in OkHttp for update downloads, allowing users on slower networks or mobile data to finish complete package downloads without socket timeout interruptions.
  - **Resilient Error Reporting:** The download worker now propagates output metadata on failures, properly transitioning the UI to a retry state instead of silently swallowing exceptions.
  - **Enhanced ABI Architecture Resolution:** Added intelligent fallback resolution in `ReleaseServiceImpl` for compatible device architectures (`arm64-v8a`) and universal APK assets, ensuring the appropriate binary is reliably chosen for each device.

## 0.21.4-Y11

🇧🇷 **Português (Brasil)**

### ✨ Novidades & Melhorias
- **Arquitetura Relacional de Mesclagem de Séries (3 em 1: Mangá, Novel e Anime):**
  - **Como Mesclar na Prática (Dica Rápida):** Basta ter duas ou mais versões da mesma obra na sua biblioteca. Toque e segure sobre a primeira capa para ativar a seleção múltipla, marque as outras versões e toque no ícone de **Mesclar** (duas setas convergentes) na barra inferior. As obras serão unificadas imediatamente em uma única entrada com capítulos combinados!
  - **Suporte Multimídia Completo:** O sistema de mesclagem de séries agora abrange todas as três mídias do Yomotsu (**Mangás/Manhwas**, **Light Novels** e **Animes**), permitindo unificar múltiplas fontes da mesma obra em uma única entrada na biblioteca.
  - **Motor Relacional SQLDelight (`14.sqm`):** Implementada a arquitetura relacional de grupos de mesclagem (`merge_group` e `merged_chapter_unit`) com suporte nativo a triggers de integridade referencial. O desmembramento (*Split*) ou remoção é instantâneo e não afeta o progresso ou o banco de dados.
  - **Costura Inteligente de Capítulos (Stitching Engine):** Sistema inteligente de agrupamento e ordenação prioritária que preenche automaticamente lacunas de capítulos ou episódios ausentes utilizando fontes alternativas.
  - **Navegação Dinâmica por Chips:** Introduzidos chips interativos na tela de detalhes para alternar instantaneamente entre a visualização mesclada unificada (`[Todas]`) ou focar em uma fonte individual (`[ManGeek]`, `[MangaFlix]`, etc.).
  - **Gerenciador de Fontes Mescladas:** Novo diálogo com ordenação por arrastar e soltar para definir a hierarquia de prioridade entre as fontes, além de opções para separar extensões específicas ou desvincular em massa.
  - **Configurações da Biblioteca:** Adicionada opção em *Mais > Configurações > Biblioteca* para habilitar ou desabilitar a mesclagem de séries.
- **Refinamento Visual dos Selos de Capa na Biblioteca (`LibraryBadges`):**
  - Removido o container de fundo escuro/cinza e preenchimentos opacos atrás do ícone da extensão e da bandeira de idioma.
  - Os selos agora flutuam de forma 100% transparente diretamente sobre a arte da capa, proporcionando um acabamento muito mais limpo e integrado.

### 🛠️ Correções
- **Reatividade do Cabeçalho da Obra ao Alternar Fontes Mescladas:**
  - Corrigido o problema em que o nome e status da extensão no cabeçalho permaneciam fixados na fonte inicial mesmo após selecionar outro chip de extensão, adicionando observação reativa de estado (`remember(state.source)` e propagação do `source` no fluxo de dados).
- **Identificação da Extensão na Lista Mesclada:**
  - Na visualização combinada (`[Todas]`), os capítulos e episódios agora exibem a extensão de procedência no subtítulo (ex.: `02/11/2026 • ManGeek`), permitindo identificar com clareza a origem de cada item.
- **Roteamento Unificado de Leitura e Reprodução:**
  - Integração do `MergedChapterLoader` com os players internos (leitor de mangás, leitor de novels e player de vídeo MPV), garantindo que cada capítulo ou episódio mesclado seja carregado a partir de sua fonte original correta.

🇺🇸 **English**

### ✨ New Features & Improvements
- **Relational Series Merging Architecture (3-in-1: Manga, Novel & Anime):**
  - **Quick How-To (Merge Tip):** Make sure you have two or more versions of the same title added to your library. Long-press the first cover to enter multi-selection mode, select the other version(s), and tap the **Merge** icon (converging arrows) on the bottom action bar. They will instantly unite into a single entry with combined chapters/episodes!
  - **Unified Multi-Media Support:** Series merging now extends across all three Yomotsu media types (**Manga/Manhwa**, **Light Novels**, and **Anime**), letting you combine multiple providers of the same title into a single cohesive library entry.
  - **SQLDelight Relational Engine (`14.sqm`):** Implemented relational merge tables (`merge_group` and `merged_chapter_unit`) backed by cascade integrity triggers. Splitting or removing merged sources is non-destructive and preserves reading history.
  - **Smart Chapter Stitching Engine:** Intelligent chapter/episode aggregation and priority pooling that automatically fills in gaps from alternative providers when chapters are missing or delayed.
  - **Dynamic Source Filter Chips:** Detail screens now feature filter chips to seamlessly toggle between the unified overview (`[All]`) and provider-specific chapter lists (`[Source A]`, `[Source B]`).
  - **Merge Sources Management Dialog:** Added drag-and-drop reordering to customize provider priority, with granular actions to split individual sources or detach all merged entries.
  - **Library Preference Toggle:** Added a setting under *More > Settings > Library* to enable or disable series merging globally.
- **Library Cover Badges Visual Refinement (`LibraryBadges`):**
  - Removed the opaque dark/grey background container and padding behind provider icons and language flags.
  - Badges now float completely transparently over the cover art, delivering a sleeker, unobstructed library grid view.

### 🛠️ Bug Fixes
- **Detail Header Reactivity Across Merge Source Chips:**
  - Fixed an issue where the provider title and status in the header remained frozen on the initial source after tapping another source chip, resolved via reactive cache keys (`remember(state.source)` and proper `source` propagation in the view model).
- **Source Origin Attribution in Merged Chapter Lists:**
  - In the unified view (`[All]`), chapter and episode subtitles now indicate their originating provider (e.g., `02/11/2026 • ManGeek`), providing clear visibility into which source serves each release.
- **Unified Reader & Player Routing:**
  - Integrated `MergedChapterLoader` across manga reader, novel reader, and MPV video player engines to ensure every merged chapter/episode correctly delegates to its underlying source.

## 0.21.4-Y10

🇧🇷 **Português (Brasil)**

### ✨ Novidades & Melhorias
- **Arquitetura de Armazenamento Dedicada (`animes/` e `novels/`):**
  - Episódios de **Animes** baixados agora são armazenados diretamente em `<Yomotsu>/animes/` (com índice de cache exclusivo `anime_dl_index_cache_v3` e proteção `.nomedia`), eliminando o aninhamento dentro da pasta de mangás.
  - Capítulos de **Light Novels** (`.txt`) e livros exportados (`.epub`) agora contam com o diretório dedicado `<Yomotsu>/novels/`.
  - **Retrocompatibilidade Transparente:** Arquivos baixados anteriormente nas pastas antigas continuam sendo reconhecidos, reproduzidos, lidos e gerenciados normalmente sem necessidade de intervenção manual.
- **Padronização e Limpeza Automática do Diretório Raiz (`mpv/`):**
  - As pastas técnicas de customização do reprodutor de vídeo (`fonts`, `scripts`, `script-opts` e `shaders`) agora ficam centralizadas dentro de `<Yomotsu>/mpv/`.
  - **Migração Automática:** Ao iniciar o aplicativo, o `StorageManager` transfere automaticamente eventuais arquivos existentes nas pastas antigas da raiz para `<Yomotsu>/mpv/` e remove os diretórios vazios excedentes, mantendo a pasta principal do Yomotsu limpa e organizada.
- **Suporte Completo a Capas Animadas (`.gif`) em Todas as Fontes e Perfis:**
  - Adicionado suporte nativo a capas e avatares animados em obras fora da biblioteca, fontes locais (`LocalSource` e `LocalAnimeSource`, preservando a animação sem conversão estática para `.jpg`) e nos backups completos de perfil de usuário (`ProfilePreferences`).

### 🛠️ Correções
- **Roteamento Inteligente entre Reprodutor Interno (MPV) e Player Externo:**
  - Corrigido o comportamento em que o reprodutor externo continuava sendo acionado após desativar a opção *"Sempre usar reprodutor externo"*, exigindo que o usuário redefinisse manualmente o aplicativo externo para *"Nenhum"*.
  - Corrigido o botão **"Player Interno"** no diálogo de seleção de qualidade do episódio para que sempre force a abertura no reprodutor nativo MPV, respeitando a escolha imediata do usuário.
- **Renderização e Encaixe de Capas Animadas (`.gif`) no Modo Panorâmico e Visualizador:**
  - Corrigido o corte vertical (topo/base) e as bordas vazias laterais em capas `.gif` personalizadas no modo **Capa Panorâmica (`16:9`)** através de escalonamento vetorial direto em Canvas (`drawWithContent`), garantindo preenchimento completo de ponta a ponta sem perda de enquadramento.
  - Corrigido o congelamento de capas `.gif` ao abrir o visualizador de capa em tela cheia (`MangaCoverDialog`), substituindo a decodificação estática por renderização animada contínua no `ReaderPageImageView`.
- **Estabilidade na Ordenação de Capítulos:**
  - Substituída a última exceção herdada (`NotImplementedError`) no ordenador padrão de capítulos (`ChapterSort.kt`) por um fallback seguro baseado na ordem da fonte (`sourceOrder`).

🇺🇸 **English**

### ✨ New Features & Improvements
- **Dedicated Media Storage Architecture (`animes/` & `novels/`):**
  - Downloaded **Anime** episodes are now stored directly under `<Yomotsu>/animes/` (backed by a dedicated `anime_dl_index_cache_v3` disk index and `.nomedia` protection), removing redundant nesting inside the manga downloads folder.
  - Downloaded **Light Novel** chapters (`.txt`) and exported books (`.epub`) now reside in their own dedicated `<Yomotsu>/novels/` directory.
  - **Seamless Backward Compatibility:** Previously downloaded files in legacy directories remain fully indexed, playable, readable, and manageable without manual file migration.
- **Root Directory Standardization & Automated Cleanup (`mpv/`):**
  - Technical video player customization folders (`fonts`, `scripts`, `script-opts`, and `shaders`) are now consolidated under `<Yomotsu>/mpv/`.
  - **Automated Migration:** On startup, `StorageManager` automatically migrates any user files from legacy root folders into `<Yomotsu>/mpv/` and removes leftover empty directories, keeping the root Yomotsu directory clean and structured.
- **End-to-End Animated Cover (`.gif`) Support Across Sources & Profiles:**
  - Added full animated `.gif` persistence and rendering for non-favorite entries, local sources (`LocalSource` and `LocalAnimeSource`, bypassing lossy `.jpg` re-encoding), and user profile backups (`ProfilePreferences`).

### 🛠️ Bug Fixes
- **Smart Internal (MPV) vs. External Player Routing:**
  - Fixed an issue where the external video player continued to launch after disabling *"Always use external player"* unless the external player app preference was manually reset to *"None"*.
  - Fixed the **"Internal Player"** action in the episode quality dialog so it strictly forces playback in the built-in MPV player.
- **Animated Cover (`.gif`) Aspect Ratio & Fullscreen Viewer Rendering:**
  - Fixed top/bottom cropping and horizontal pillarboxing on custom `.gif` covers in **Panorama Cover (`16:9`)** mode using direct Canvas matrix scaling (`drawWithContent`), ensuring full edge-to-edge coverage while preserving the complete animation frame.
  - Fixed animated `.gif` covers freezing into static bitmaps when opened in the fullscreen cover dialog (`MangaCoverDialog`) by routing animated drawables directly through `ReaderPageImageView`.
- **Chapter Sorting Resilience:**
  - Replaced the last remaining `NotImplementedError` in `ChapterSort.kt` with a safe `sourceOrder` fallback.

## 0.21.4-Y9

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Limpeza e estabilidade do código:**
  - Revisão geral do código para remover pendências herdadas (`TODO` e `NotImplementedError`), trocando falhas inesperadas por tratamento de erro seguro.
  - Alguns pontos agora usam um valor padrão seguro em vez de interromper o app. Em recursos ainda não suportados, a função retorna vazio.
- **Mais resiliência nos rastreadores:**
  - 9 serviços de rastreamento (AniList, Bangumi, Comick, Hikka, MangaBaka, Shikimori, entre outros) agora lidam melhor com status novos, formatos não documentados ou dados incompletos, sem derrubar o rastreador.
- **Leitor de mangá mais estável:**
  - O adaptador de páginas (`PagerViewerAdapter`) agora trata transições inesperadas sem fechar o leitor.
- **Buscas em servidores próprios:**
  - Kavita, Komga e Suwayomi retornam lista vazia em buscas não suportadas, sem gerar exceção.
- **Manutenção interna:**
  - 35 arquivos revisados para remover avisos antigos do compilador.

🇺🇸 **News, Improvements & Fixes (English):**
- **Code cleanup and stability:**
  - General code review removing inherited pending items (`TODO` and `NotImplementedError`), replacing unexpected failures with safe error handling.
  - Some places now use a safe default instead of stopping the app. For features that are not supported yet, the function returns empty.
- **More resilient trackers:**
  - 9 tracking services (AniList, Bangumi, Comick, Hikka, MangaBaka, Shikimori, and more) now handle new statuses, undocumented formats or incomplete data without breaking the tracker.
- **More stable manga reader:**
  - The page adapter (`PagerViewerAdapter`) now handles unexpected transitions without closing the reader.
- **Self-hosted server searches:**
  - Kavita, Komga and Suwayomi return an empty list on unsupported searches, without throwing exceptions.
- **Internal maintenance:**
  - 35 files reviewed to remove old compiler warnings.

## 0.21.4-Y8

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Ocultação Dinâmica do Floating Dock ao Rolar (Hide-on-Scroll):**
  - A barra inferior flutuante (*Floating Glass Dock*) agora se recolhe automaticamente ao rolar para baixo nas telas de **Navegar/Explorar**, liberando área útil de visualização para as listas.
  - Ao rolar para cima ou alternar entre abas e mídias, a doca reaparece instantaneamente de forma suave, no mesmo padrão consagrado da Biblioteca.
- **Seletor Superior de Mídias Retrátil:**
  - O seletor de mídias do topo (**Mangás**, **Animes**, **Light Novels**) na tela de Navegação agora conta com animação fluida de recolhimento e expansão sincronizada com o movimento de rolagem.
- **Acesso Total às Extensões e Fontes no Fim da Lista (+84dp):**
  - Implementada compensação de espaçamento inferior (`+84dp`) em todas as telas de extensões, fontes e migração. Os itens no final da lista nunca mais ficam encobertos ou inacessíveis atrás da barra flutuante, mesmo quando ela estiver visível.
- **Experiência Unificada nos 3 Universos:**
  - Comportamento idêntico, consistente e polido aplicado simultaneamente para **Mangás**, **Animes** e **Light Novels**.

🇺🇸 **News, Improvements & Fixes (English):**
- **Dynamic Floating Dock Auto-Hide on Scroll:**
  - The bottom *Floating Glass Dock* now smoothly hides when scrolling down across the **Browse** screen, freeing up maximum screen real estate for lists.
  - Scrolling up or switching tabs and media immediately brings the dock back into view, matching the refined Library interaction pattern.
- **Collapsible Top Media Selector:**
  - The top media selector (**Manga**, **Anime**, **Light Novels**) in the Browse section now features seamless expand/collapse animations synced with list scrolling.
- **Unobstructed Bottom Extensions & Sources Access (+84dp Offset):**
  - Added smart bottom padding (+84dp) to all extension, source, and migration lists. Items at the bottom of the feed are no longer blocked or unclickable behind the floating dock.
- **Unified Experience Across all 3 Media Types:**
  - Consistent, identical scroll interaction and layout protection delivered across **Manga**, **Anime**, and **Light Novels**.

## 0.21.4-Y7

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Navegação em Floating Glass Dock:**
  - Barra inferior transformada em uma doca flutuante com cantos suaves de 32dp, acabamento translúcido premium (94% de opacidade) e contorno neon sutil que harmoniza com a paleta do tema.
  - Rolagem contínua na Biblioteca por trás da doca com compensação inteligente (+84dp) para nunca cobrir as capas.
- **Capas Modernizadas com Curvatura de 12dp:**
  - Curvatura refinada de 12dp aplicada de forma global e uniforme na Biblioteca, Explorar, Histórico, Atualizações e Detalhes.
- **Badges Translúcidos Minimalistas:**
  - Indicadores de capítulos/episódios não lidos e downloads com cantos de 6dp e 90% de opacidade.
- **Micro-cápsulas Neon na Tela de Detalhes:**
  - Botões de ação rápida (*Na biblioteca, Intervalo, Monitorar e WebView*) redesenhados em cápsulas independentes com cantos de 12dp, fundo translúcido e bordas neon quando ativos, compartilhado universalmente por Mangás, Animes e Novels.
- **Leitor de Mangá Modernizado (Glass Bars):**
  - Barras superior e inferior flutuantes com efeito vidro translúcido (cantos de 28dp) e contorno neon.
  - Seletores de capítulos do *ChapterNavigator* envolvidos em pílulas flutuantes com elevação e contorno luminoso.
- **Reprodutor MPV OSD & Glass Sheets:**
  - Folhas inferiores do reprodutor (Episódios, Qualidade, Legendas, Áudio e Anime4K) com cantos arredondados de 28dp e visual translúcido.
  - Botão *Pular Abertura* (AniSkip) redesenhado em pílula de 20dp com realce neon dinâmico.
- **Performance & Smart Prefetch (Leitura Instantânea):**
  - O `HttpPageLoader` agora mantém até 10 páginas à frente pré-carregadas em blocos paralelos (4 a 8 páginas por requisição), eliminando esperas ao folhear rapidamente.
  - Modos Webtoon e Pager pré-carregam o próximo capítulo em segundo plano ao atingir as últimas 8 páginas.
  - Cache de disco expandido de 100 MB para 350 MB com limpeza LRU automática.
  - Paralelismo do pipeline de decodificação Coil 3 aumentado para 4 threads dedicadas.
- **Correções & Estabilidade:**
  - Correção de conflitos de preenchimento (`padding`) no Compose para barras de gestos e botões de navegação virtuais.
  - Preservação total de proporção para capas panorâmicas sem distorção.

🇺🇸 **News, Improvements & Fixes (English):**
- **Floating Glass Dock Navigation:**
  - Redesigned bottom navigation bar into a modern floating dock featuring 32dp rounded corners, frosted glass translucency (94% opacity), and subtle neon theme accents.
  - Continuous library scrolling behind the dock with smart bottom padding offset (+84dp) preventing any cover clipping.
- **Modernized 12dp Cover Rounding:**
  - Refined 12dp corner radiuses applied uniformly across Library, Browse, History, Updates, and Details.
- **Translucent Minimalist Badges:**
  - Chapter/episode count and download badges with 6dp rounded corners and 90% opacity.
- **Neon Micro-Capsules on Details Screen:**
  - Quick-action buttons (*In library, Fetch interval, Tracking, and WebView*) styled as independent micro-capsules with 12dp corners, translucent fill, and neon borders when active across Manga, Anime, and Novels.
- **Modernized Manga Reader (Glass Bars):**
  - Floating translucent top and bottom toolbars with 28dp rounded curves and neon contours.
  - Chapter navigator slider indicators wrapped in floating pills with elevation shadows.
- **MPV Player OSD & Glass Sheets:**
  - All player bottom sheets (Episodes, Quality, Subtitles, Audio, Anime4K) updated with 28dp rounded corners and frosted glass aesthetic.
  - Redesigned *Skip Opening* (AniSkip) button into a 20dp neon pill.
- **Performance & Smart Prefetch (Instant Reading):**
  - Page prefetch buffer expanded to keep up to 10 pages ahead in memory via parallel request chunks (4-8 pages per batch).
  - Seamless background downloading of the next chapter within the last 8 pages in Webtoon and Pager viewers.
  - Disk LRU cache expanded from 100 MB to 350 MB with automatic rotation.
  - Image decoding concurrency boosted to 4 parallel threads in Coil 3.
- **Fixes & Stability:**
  - Resolved Compose window insets padding ambiguities on gesture and 3-button navigation devices.
  - Preserved full aspect-ratio integrity for custom and wide covers without distortion.

## 0.21.4-Y6

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Tema Dinâmico Baseado na Capa:**
  - O motor de temas analisa a arte da capa em tempo de execução e projeta a paleta cromática na tela de detalhes (botões de ação, chips de gênero e destaques visuais).
  - Suporte universal e consistente nos 3 mundos: Mangás, Animes e Light Novels.
  - Total aderência ao modo de alto contraste para telas AMOLED (Preto Absoluto).
  - Controle em: Configurações > Aparência > Tema baseado na capa.
- **Agrupamento de Atualizações por Obra:**
  - Múltiplos capítulos ou episódios de um mesmo título lançados na mesma data são agrupados sob um único card mestre no feed de Atualizações.
  - Inclusão de chip interativo (`+N`) para expansão e recolhimento instantâneo em tempo de execução.
  - Controle em: Configurações > Aparência > Agrupar atualizações por título.
- **Ciclo de Auto-Exclusão de Armazenamento para Animes e Novels:**
  - Nova categoria dedicada "Excluir episódios" integrada em Configurações > Downloads.
  - Remoção automática programada de episódios após a reprodução (com limites configuráveis por janelas de retenção) e ao marcar manualmente como visto.
  - Exclusão automática de capítulos lidos integrada ao leitor nativo de Light Novels.
- **Pós-Processamento Neural Anime4K v4.0.1 (libmpv):**
  - Integração de 39 shaders GLSL oficiais executados diretamente na GPU através do MPV.
  - Perfis selecionáveis: Modo A (Restauração CNN), Modo B (Suavização CNN) e Modo C (Fidelidade / Denoise) na folha de opções avançadas do reprodutor com aviso em tela (OSD).
- **Correção no AniList e Shikimori (GraphQL):**
  - Solucionada a falha de comunicação com as APIs do AniList e Shikimori que impedia a busca e vinculação de obras com erro de sintaxe HTTP 400.
- **Refinamentos Visuais e Fidelidade Cromática:**
  - Esquema de cores atualizado para Material Design 3 Fidelity, preservando saturação e cores vivas reais das capas sem achatamento pastel.
  - Extração ponderada por densidade e vivacidade (`População × Saturação²`), preservando tons dourados e iluminados.
  - Mini card do perfil na aba Mais agora reflete o gradiente multicolorido do título equipado (ex: Rei Demônio).
  - Botão de rastreamento padronizado para "Monitorar" em linha única, tags translúcidas e desfoque aprimorado na capa panorâmica.
- **Estabilidade Técnica:**
  - Correção na injeção de shaders GLSL no MPV e conversão segura de buffers de hardware no Coil 3.

🇺🇸 **News, Improvements & Fixes (English):**
- **High-Fidelity Dynamic Cover Theming:**
  - Real-time cover palette extraction engine that dynamically styles action controls, category chips, and visual accents on the details screen.
  - Universal, consistent support across all 3 media types: Manga, Anime, and Light Novels.
  - Native compatibility with Pure black (AMOLED) high-contrast rendering.
  - User toggle under: Settings > Appearance > Theme based on cover.
- **Consolidated Updates Feed Grouping:**
  - Multiple chapters or episodes released for the same title on the same date are grouped under a single master card with an expandable badge (`+N`).
  - User toggle under: Settings > Appearance > Group updates by title.
- **Automated Storage & Cache Lifecycle for Anime & Novels:**
  - Added dedicated "Delete episodes" configuration group under Settings > Downloads.
  - Automatic purge of watched local files and upon manual view state changes, extended to the Light Novel reader.
- **Anime4K v4.0.1 Neural Post-Processing (libmpv):**
  - Integrated 39 official GLSL shaders running directly on the GPU via MPV (Modes A, B, and C) with real-time OSD notifications.
- **Resolved HTTP 400 Bad Request on AniList & Shikimori:**
  - Fixed multi-dollar GraphQL raw string interpolation under Kotlin 2.0.
- **UI & Architectural Polish:**
  - Material Design 3 Fidelity color specification preserving authentic hues.
  - Weighted color extraction algorithm (`Population × Saturation²`) protecting high-luminance tones.
  - Profile summary card username dynamically renders the equipped title's linear color gradient.
  - Standardized single-line tracking button ("Monitorar"), translucent chips, and enhanced backdrop blur.
- **Technical Stability:**
  - Fixed GLSL shader path dispatch in libmpv and added hardware bitmap conversion safeguards in Coil 3.

## 0.21.4-Y5

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Modo Imersivo na Biblioteca (Scroll to Hide):**
  - Ao rolar a biblioteca para baixo, o seletor superior de mídia e a barra de navegação inferior recolhem suavemente, liberando a tela inteira para exibição das capas.
  - Ao rolar para cima ou alternar de categoria, as barras reaparecem instantaneamente.
- **Seletor de Mídia e Filtros Rápidos Segmentados:**
  - Substituição dos botões antigos por botões segmentados simétricos e com largura total (`[ 📖 Mangás | 🎬 Animes | 📚 Light Novels ]`) no padrão oficial Material 3.
  - Linhas de filtros proporcionais e alinhadas em Pesquisar, Atualizações e Histórico (`[ Todos | Mangás | Animes | Novels ]`).
- **Novo Balanceamento de XP e Níveis (1 ao 1000):**
  - Progressão justa e satisfatória: 10 XP por capítulo lido ou baixado, 36 XP por episódio assistido e 15 XP por episódio baixado.
  - Nível 10 (*Desperto*) conquistado com ~75 a 100 capítulos (~1.000 XP).
  - Nível 501 (*Lendário - Soberano do Tempo*) desbloqueado exatamente com 30.000 capítulos lidos (300.000 XP).
  - Nível 1000 (*Deus Supremo do Yomotsu*) cravado em ~110.000 capítulos ou ~30.500 episódios.
- **Reformulação das Conquistas:**
  - Metas justas de longo prazo em 10 níveis balanceados (Bronze 1–4, Prata 5–7, Ouro 8–9 e Rubi 10), com tetos em 5.000 capítulos e 1.500 episódios.
- **Estabilidade e Desempenho:**
  - Otimizações no consumo de memória durante a rolagem de grades longas e transições suaves entre abas.

🇺🇸 **News, Improvements & Fixes (English):**
- **Immersive Library Mode (Scroll to Hide):**
  - Scrolling down the library grid smoothly collapses both the top media selector and the bottom navigation bar, offering an edge-to-edge view with an extra row of covers.
  - Scrolling slightly upward or switching categories restores all bars immediately.
- **Full-Width Segmented Media Selector & Quick Filters:**
  - Replaced older chips with official Material 3 segmented buttons (`[ 📖 Manga | 🎬 Anime | 📚 Light Novels ]`) with equal width distribution.
  - Symmetrical quick filter rows across Search, Updates, and History (`[ All | Manga | Anime | Novels ]`).
- **Rebalanced XP Math & 1000-Level Progression:**
  - Fair, rewarding progression curve: 10 XP per chapter read or downloaded, 36 XP per anime episode watched, 15 XP per episode downloaded.
  - Level 10 (*Awakened*) reached around ~75 to 100 chapters (~1,000 XP).
  - Level 501 (*Legendary Tier - Time Sovereign*) unlocked at exactly 30,000 chapters read (300,000 XP).
  - Level 1000 (*Supreme God of Yomotsu*) milestone reached at ~110,000 chapters or ~30,500 anime episodes.
- **Balanced Achievements Overhaul:**
  - Replaced unreachable 30,000-chapter targets with 10 balanced milestone tiers (Bronze, Silver, Gold, Ruby), capping at 5,000 chapters and 1,500 episodes.
- **Stability & Performance:**
  - Optimized memory consumption during grid scrolling and stutter-free tab transitions.

## 0.21.4-Y4

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Monitoramento de Animes Completo (Trackers):**
  - Suporte completo a AniList, MyAnimeList, Kitsu, Shikimori e Bangumi ao visualizar animes.
  - As buscas e sincronizações agora consultam os catálogos oficiais de animes de cada plataforma (em vez de mangás), salvando contagem de episódios e status adequados (*Assistindo*, *Pretendo assistir*, *Repetindo*).
  - Filtro inteligente que oculta rastreadores exclusivos de mangá na aba de animes.
  - Compatibilidade e preservação total do **Perfil Yomotsu** (XP, títulos e insígnias).
- **Suporte Nativo a Animes Locais:**
  - Nova fonte dedicada para animes armazenados na pasta `localanime` do dispositivo.
  - Geração automática de miniaturas para episódios de vídeo locais e suporte à edição de capa personalizada da obra.
- **Refinamento da Transmissão Google Cast (Chromecast):**
  - Streaming aprimorado tanto para animes da web quanto arquivos locais pelo servidor proxy NanoHTTPD (suporte a HTTP Range Requests e rotação de portas sem conflito).
  - Seleção otimizada de faixas de áudio e legendas compatíveis com receptores Cast padrão.
- **Downloads de Novels:**
  - Espelhamento de capítulos baixados em texto limpo (`chapter.txt`) na pasta de downloads do Yomotsu.

🇺🇸 **News, Improvements & Fixes (English):**
- **Full Anime Tracking Support:**
  - Added native anime tracking for AniList, MyAnimeList, Kitsu, Shikimori, and Bangumi.
  - Searches and list updates now target anime entries, tracking episode progress and anime-specific statuses (*Watching*, *Plan to watch*, *Rewatching*).
  - Automatically hides manga-only trackers when inspecting anime entries.
  - Full compatibility and seamless synchronization with the **Yomotsu Profile**.
- **Local Anime Source:**
  - Dedicated source for local video series placed in the `localanime` directory.
  - Automatic episode thumbnail generation and support for custom series cover art.
- **Google Cast Improvements:**
  - Polished local and web media casting via internal NanoHTTPD proxy server.
  - Improved subtitle and audio track handling for standard Google Cast receivers.
- **Novel Downloads:**
  - Mirroring downloaded novel chapters into clean UTF-8 `chapter.txt` in the Yomotsu downloads directory.

## 0.21.4-Y3

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Transmissão Nativa via Google Cast (Chromecast):** Assista aos seus animes favoritos diretamente na Smart TV, Android TV ou Chromecast, sem necessidade de apps externos ou configurações complexas.
- **Servidor Proxy Local Anti-Bloqueio (`NanoHTTPD`):** Sistema inteligente em segundo plano que injeta automaticamente cabeçalhos restritivos (`Referer` e `User-Agent`) e reescreve segmentos HLS (m3u8), contornando erros como `403 Forbidden` nas extensões de vídeo.
- **Transmissão de Arquivos Locais:** Suporte completo à transmissão de episódios baixados na memória interna do aparelho com aceleração por *HTTP Range Requests*.
- **Painel de Controle Remoto Dedicado (`CastScreen`):** Interface moderna com controles de reprodução (Play, Pause, +/-10s), seleção de faixas de legendas e áudio, alternância de qualidade e visualização da capa do anime.
- **Fila Contínua de Episódios:** Transição automática para o próximo episódio diretamente na TV quando o atual chega ao fim, mantendo o player móvel pausado.
- **Sincronização de Minutagem:** Continuidade perfeita ao desconectar; o player do celular retoma a reprodução exatamente no segundo em que a TV parou.
- **Interface Polida:** Corrigido o indicador de carregamento persistente no botão de Cast, exibindo agora o glifo estático oficial do Chromecast.

🇺🇸 **News, Improvements & Fixes (English):**
- **Native Google Cast (Chromecast) Support:** Stream your favorite anime directly to any Smart TV, Android TV, or Chromecast device without requiring external media players or complex setup.
- **Built-in Anti-Hotlink Local Proxy Server (`NanoHTTPD`):** Seamless background proxying that injects required anti-leech headers (`Referer`, `User-Agent`) and rewrites HLS (m3u8) manifests on the fly, preventing `403 Forbidden` errors from online sources.
- **Local Storage Streaming:** Full support for casting downloaded episodes stored on your device via internal HTTP streaming with *Range Requests* support.
- **Dedicated Remote Control UI (`CastScreen`):** Clean and responsive interface featuring playback controls (Play, Pause, +/-10s seek), audio & subtitle track pickers, quality selector, and media artwork preview.
- **Seamless Playlist & Autoplay:** Automatically queues and streams the next episode directly to the remote receiver without audio/video playback bleeding onto the mobile device.
- **Playback Position Continuity:** Zero-loss progress synchronization; disconnecting the Cast session automatically resumes local playback on your phone at the exact second where the TV stopped.
- **Visual Polish:** Fixed an issue where the Cast button displayed an infinite purple spinner, now correctly showing the official static Chromecast icon.

## 0.21.4-Y2

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Remoção de Texto por IA (AOT-GAN):** Com a opção ativada, o texto original sobre a arte é apagado por uma rede neural que reconstrói o fundo, em vez de pintar uma caixa de cor chapada. Roda em processo isolado (`:inpaint`), baixa o modelo (~11 MB) na primeira vez com aviso e mostra o progresso na notificação. Se o modelo não estiver disponível, o aparelho não for compatível ou houver falhas seguidas, o app mantém a limpeza rápida por cor.
- **Qualidade do AOT-GAN:** Balões brancos fechados ficam de fora, linhas vizinhas ainda não traduzidas são protegidas, a máscara segue o contorno das letras e texto sobre fundo liso não passa pela rede. A tradução sobre a área reconstruída ganha contorno para continuar legível.
- **Correção de Lentidão:** Removida uma otimização de afinidade de CPU que prendia o processamento em um único núcleo em aparelhos com 1 núcleo prime. O serviço de remoção de texto agora roda com prioridade alta.
- **PaddleOCR em Tiras Longas de Webtoon:** Tiras compridas são fatiadas em janelas com sobreposição, em vez de espremidas num detector de 960 px. Linhas de balões que antes eram ignoradas agora são lidas. Confiança mínima ajustada de 0,50 para 0,40.
- **Balões Mais Bem Agrupados:** Linhas do mesmo balão são unidas mesmo perto do rabicho, a busca pelas paredes laterais é mais ampla e o tamanho da letra no ML Kit usa a mediana dos símbolos.
- **Falas Sem Sobreposição:** Traduções no mesmo balão ou muito próximas não se sobrepõem mais, e uma tradução não cobre o texto vizinho ainda não traduzido.
- **Balões com Degradê ou Aura:** Balões de habilidade e efeitos não recebem mais retângulo chapado, e a limpeza respeita melhor as bordas ovais.
- **Tradução Mais Confiável (Gemini/OpenRouter):** Proteção contra deslocamento de falas quando a IA funde duas linhas num único item; essas linhas são refeitas em vez de bagunçar o restante da página.
- **Glossário Inteligente por Obra (IA + Filtro Automático por Gênero + 529 Termos):** **✨ Gerar com IA** cria personagens protegidos, títulos, técnicas e lugares exclusivos da obra com Gemini/OpenRouter, e **🎯 Termos da Obra** filtra offline, pelo título, gêneros e sinopse, apenas os pacotes compatíveis. Também há as predefinições **Termos Manhwa** (293 termos) e **Termos Mangá** (236 termos), aplicadas com um toque no leitor.
- **Filtro Anti-Marcas d'Água e Créditos de Scanlation:** Bloqueio automático de links, créditos de staff e marcas de fim de capítulo, preservando a arte original.
- **Hifenização Automática em Balões Estreitos:** Quebra silábica em português no leitor, mantendo a fonte legível em balões verticais.
- **PaddleOCR Multilíngue:** Preparação para reconhecimento em coreano, japonês e outros idiomas com modelos carregados sob demanda.
- **Gemini 1.5 Flash como Modelo Inicial:** Qualquer modelo que você já tenha configurado continua sendo respeitado.
- **Identidade Visual:** Ícone oficial e adaptativo do Yomotsu em todas as densidades, e o título "Detector DBNet" perdeu o sufixo "(experimental)".

🇺🇸 **News, Improvements & Fixes (English):**
- **AI Text Removal (AOT-GAN):** When enabled, source text over artwork is erased by a neural network that reconstructs the background instead of painting a flat-color box. It runs in an isolated `:inpaint` process, downloads its model (~11 MB) on first use with a notice, and reports progress in the notification. If the model is unavailable, the device is unsupported, or pages fail repeatedly, the app keeps the fast color-based cleanup.
- **AOT-GAN Quality:** Closed white balloons are skipped, untranslated neighboring lines are protected, masks follow glyph outlines, and text on flat backgrounds bypasses the network. Translations drawn over a reconstructed area get an outline to stay legible.
- **Slowdown Fixed:** Removed a CPU-affinity optimization that pinned processing to a single core on SoCs with one prime core. The text-removal service now runs with high priority.
- **PaddleOCR on Tall Webtoon Strips:** Long strips are sliced into overlapping tiles instead of being squeezed through a 960 px detector input. Balloon lines that were previously missed are now read. Minimum confidence lowered from 0.50 to 0.40.
- **Better Balloon Grouping:** Lines of the same balloon are merged even near the tail, balloon-edge scanning reaches farther, and ML Kit glyph size now uses the median symbol.
- **No More Overlapping Dialogue:** Translations in the same or adjacent balloons no longer overlap, and a translation no longer covers neighboring untranslated text.
- **Gradient and Aura Balloons:** Skill bubbles and effect balloons no longer receive flat opaque fills, and cleanup follows rounded balloon contours more closely.
- **More Reliable Translation (Gemini/OpenRouter):** Protection against dialogue index shifting when the model merges two lines into one item; those lines are retried instead of misaligning the rest of the page.
- **Smart Per-Series Glossary (AI + Genre Filter + 529 Terms):** **✨ Generate with AI** creates protected character names, titles, techniques and places unique to the series using Gemini/OpenRouter, and **🎯 Work Terms** filters offline, by title, genres and synopsis, only the matching packs. **Manhwa Terms** (293) and **Manga Terms** (236) presets are available with one tap in the reader.
- **Anti-Watermark and Scanlation Credit Filter:** Automatically skips links, staff credits and chapter-end markers while preserving the original art.
- **Automatic Hyphenation for Narrow Bubbles:** Native Portuguese word hyphenation in the reader keeps fonts legible in tall balloons.
- **Multilingual PaddleOCR:** Groundwork for Korean, Japanese and other languages with on-demand model loading.
- **Gemini 1.5 Flash as Initial Model:** Any model you have already configured is still respected.
- **Branding:** Official adaptive Yomotsu icon at all densities, and the "DBNet Detector" title no longer carries the "(experimental)" suffix.

## 0.21.3-Y1

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Backup e Restauração de Extensões Privadas e Plugins:** O sistema de backup (.tachibk) agora empacota e restaura automaticamente todas as extensões privadas de anime (.ext) e plugins de light novel (.js/.json), sem necessidade de reinstalação manual.
- **Suporte Oficial e Completo a Players Externos (VLC, MPV, MX Player):** Roteamento nativo e inteligente da reprodução de vídeos para reprodutores externos com sincronização bidirecional de posição assistida, progresso e conclusão no histórico do Yomotsu.
- **Detecção Robusta de Players no Android 11+:** Adicionadas regras explícitas de visibilidade de pacotes (<queries>) e resolução direta de aplicativos de mídia instalados, além de contingência (fallback) automática para o seletor nativo do Android.
- **50 Molduras de Avatar por Nível de Perfil:** Sistema de customização de avatar expandido para 50 níveis progressivos de molduras (do Nível 1 ao 1000) com distinções visuais graduais por raridade.
- **Suporte Completo a Formato de Horário (12h / 24h):** Configuração dedicada em Aparência para alternar a exibição de horários nos modos 12 horas (AM/PM), 24 horas ou alinhados ao padrão do sistema.
- **Estabilidade no Carregamento de Capas e Manhwas:** Restauração do motor base estável de carregamento de imagens e interceptadores de rede, sanando a lentidão e travamentos na exibição de capas e páginas.
- **Aprimoramentos no Leitor de Novels:** Estabilização do mecanismo de Leitura em Voz Alta (TTS) e otimização na troca contínua de capítulos.
- **Fila de Downloads e Extensões:** Correção de inconsistências na fila de downloads em segundo plano e validação segura de repositórios.

🇺🇸 **News, Improvements & Fixes (English):**
- **Automated Backup & Restore for Private Extensions and Plugins:** The backup system (.tachibk) now natively packages and restores installed private anime extensions (.ext) and novel plugins (.js/.json), eliminating manual reinstalls.
- **Full External Video Player Integration (VLC, MPV, MX Player):** Seamlessly route video playback to external players with full bi-directional progress and watch history synchronization.
- **Android 11+ Media Player Discovery & Fallback:** Declared explicit package visibility queries (<queries>) to reliably detect third-party players, paired with an automatic fallback to the native system app chooser.
- **50 Avatar Border Progression Tiers:** Expanded profile avatar customization with 50 progressive border tiers (scaling from Level 1 to 1000) reflecting user milestones.
- **Configurable 12h / 24h Time Format:** Added appearance preference to customize timestamps in 12-hour (AM/PM), 24-hour, or system-aligned display.
- **Cover Art & Manhwa Reader Loading Stability:** Restored the core stable baseline for image decoders and network interceptors, resolving slow cover loading and reader stuttering.
- **Novel Reader Engine Polish:** Enhanced Text-to-Speech (TTS) lifecycle stability and seamless chapter transition performance.
- **Download Queue & Extension Fixes:** Fixed background download queue stalling and stabilized repository synchronizations.

## 0.21.0-Y4

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Exportador de Light Novels para EPUB (.epub):** Exporte qualquer Light Novel baixada diretamente para um arquivo `.epub` padronizado e já traduzido em Português (compatível com ReadEra, Google Play Livros, Kindle e Moon+ Reader) pelo menu da obra ou dentro das configurações do leitor.
- **Downloads de Novels na Pasta Oficial do Yomotsu:** Os capítulos baixados e os livros `.epub` exportados de Novels agora são salvos diretamente dentro da pasta oficial `downloads/` do Yomotsu (organizados por Fonte > Obra > Capítulo), mantendo apenas a versão traduzida de forma limpa e compacta.
- **Motores e Modelos de Tradução Independentes (Mangá vs. Novel):** Adicionada configuração de modelo de IA (`Gemini` / `OpenRouter`) exclusiva para Novels, permitindo usar modelos diferentes no Mangá e na Novel sem que um altere o outro, além de suporte ao motor **DeepL** e aplicação automática do **Glossário da Obra** nas traduções de Novels.
- **Tipografia Avançada e Novos Controles no Leitor de Novels:** Adicionados controles de família de fonte (Sem Serifa, Serifa e Monoespaçada), espaçamento de linha, margens laterais, texto justificado, rolagem pelos botões de volume, renderização de ilustrações inline nos capítulos, Timer de Sono e avanço automático de capítulos na narração.
- **Compatibilidade Expandida de Plugins de Novel (LNReader):** Motor QuickJS aprimorado com suporte completo a seletores DOM (`cheerio`), criptografia `CryptoJS` AES-GCM/CBC, `urlencode` e cookies de WebView/Cloudflare.
- **Player de Anime Turbinado (AniSkip, Segurar para 2x e Capítulos):** Integração nativa com **AniSkip** (botões para pular Abertura/Encerramento), gesto de segurar na tela para velocidade **2x**, barra de progresso com capítulos do vídeo e indicador de buffer, botão de **Pular Introdução (+85s)**, lista rápida de episódios dentro do player e seletor de qualidade ao baixar ou assistir.
- **Miniaturas, Sinopses e Selo Filler nos Episódios de Anime:** A lista de episódios agora exibe a miniatura (thumbnail 16:9), o selo **FILLER** e a sinopse expansível de cada episódio quando fornecidos pela extensão.
- **Capa Panorâmica na Tela da Obra:** Toque e segure sobre a capa da obra (ou ative nas configurações de Aparência) para alternar para o modo **Capa Panorâmica**, que preenche todo o quadro superior de ponta a ponta sem cortar a arte.
- **Melhorias no Leitor e Tradutor de Mangás:** Divisão automática de páginas duplas largas (Double-Page Split), toque duplo com zoom focado no ponto tocado, pré-carregamento inteligente de páginas no modo Pager e limpeza das bordas do Inpainter para eliminar linhas brancas em fundos escuros.

🇺🇸 **News, Improvements & Fixes (English):**
- **Light Novel EPUB Exporter (.epub):** Export any downloaded Light Novel directly into a standardized, translated `.epub` book (compatible with ReadEra, Google Play Books, Kindle, and Moon+ Reader) from the series toolbar or reader settings.
- **Novel Downloads in Official Yomotsu Folder:** Downloaded novel chapters and exported `.epub` books are now saved directly inside Yomotsu's official `downloads/` directory (`Source > Series > Chapter`), keeping only the translated version in a clean, compact structure.
- **Independent Translation Engines & AI Models (Manga vs. Novel):** Added a dedicated LLM model setting (`Gemini` / `OpenRouter`) specifically for Novels so Manga and Novel models never overwrite each other, alongside **DeepL** engine support and automatic **Series Glossary** enforcement in Novel translations.
- **Advanced Typography & Controls in Novel Reader:** Added custom font family selection (Sans-Serif, Serif, Monospace), line height, side margins, text justification, volume-button scrolling, inline chapter illustrations, Sleep Timer, and automatic chapter advance during narration.
- **Expanded Novel Plugin Compatibility (LNReader):** Upgraded QuickJS runtime with full DOM traversal (`cheerio`), `CryptoJS` AES-GCM/CBC decryption, `urlencode`, and WebView/Cloudflare cookie synchronization.
- **Upgraded Anime Player (AniSkip, Hold-for-2x & Video Chapters):** Native **AniSkip** integration (Skip OP/ED buttons), long-press gesture for **2x speed** boost, seekbar with video chapter markers and buffer progress, **+85s Intro Skip**, in-player episode switcher dialog, and stream quality selector for both streaming and downloads.
- **Anime Episode Thumbnails, Summaries & Filler Badges:** Episode lists now render 16:9 episode preview thumbnails, **FILLER** badges, and expandable episode summaries when provided by the source.
- **Panorama Cover Mode:** Long-press the series cover in the details screen (or toggle in Appearance settings) to switch to **Panorama Cover** mode, stretching edge-to-edge without cropping top or bottom artwork.
- **Manga Reader & Translator Enhancements:** Added automatic double-page split for wide scans, focal-point double-tap zoom, smart 3-page preloading in Pager mode, and Inpainter edge clamping to eliminate white border artifacts on dark pages.

## 0.21.0-Y3

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Novo Editor Manual de Balões & Toque Direto:** Toque simples sobre qualquer balão traduzido no leitor para abrir o editor e ajustar o texto na hora.
- **Redimensionamento Fino do Balão:** Adicionados controles de `+` e `-` para expandir ou encolher a largura e altura do balão, garantindo encaixe perfeito do texto.
- **Cor de Fundo Personalizável:** Escolha entre fundo Branco, Preto ou Transparente para cobrir 100% o texto original em qualquer cena.
- **Exclusão Rápida de Balões:** Botão de lixeira no editor para remover facilmente qualquer detecção desnecessária.
- **Visualização do Texto Original:** Exibição do texto original em inglês detectado pelo OCR no topo do diálogo para referência durante a edição.
- **Suporte Aprimorado para Webtoon/Manhwa:** Coordenadas de toque perfeitamente calibradas para leitura contínua vertical e modo página.
- **Prevenção de Cortes por Limite de Tokens:** O envio de páginas para a IA agora é fatiado em lotes otimizados, evitando que capítulos longos fiquem cortados pela metade ou com balões sem traduzir.
- **Filtro de Idiomas das Extensões:** Corrigida a duplicidade na lista de idiomas, separando claramente Português (Brasil) de Português (Portugal).
- **Armazenamento Seguro de Traduções:** Corrigido erro de parsing JSON ao salvar balões manuais em capítulos recém-baixados.

🇺🇸 **News, Improvements & Fixes (English):**
- **Complete Manual Balloon Editor & Tap-to-Edit:** Tap directly on any translated speech bubble in the reader to open the editor dialog immediately.
- **Fine-Grained Balloon Resizing:** Added `+` and `-` controls to adjust balloon width and height for a perfect text fit.
- **Custom Background Colors:** Select between White, Black, or Transparent backgrounds to cleanly mask original text in any scene.
- **Delete Unwanted Balloons:** Dedicated trash bin action in the editor to quickly remove misplaced detections.
- **Original Text Preview:** Displays OCR-detected original text at the top of the editor dialog for quick reference.
- **Full Webtoon/Manhwa Viewer Support:** Touch coordinates and hitboxes are now precisely mapped across both vertical strip and paged reader modes.
- **Token Truncation Prevention:** Comic pages are now processed in optimized batches to prevent long chapters from hitting LLM token limits and cutting off translations.
- **Language Filter Localization:** Fixed duplicate language entries in extension filters, correctly distinguishing Portuguese (Brazil) from Portuguese (Portugal).
- **Translation Storage Fix:** Resolved JSON parsing error when saving manual translations on newly downloaded chapters.


## 0.21.0-Y2

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Prompt de IA Abrasileirado para Quadrinhos:** Novo sistema de tradução com IA adaptado especificamente para português brasileiro (pt-BR). O prompt sintetiza e condensa diálogos usando linguagem coloquial, contrações e expressões naturais de quadrinhos e mangás brasileiros (como *tá*, *pra*, *cara*, *bora*), garantindo que as falas caibam perfeitamente dentro dos balões de fala sem transbordar.
- **Preservação de Arte e Contornos de Balões:** Refinamento completo da geometria de limpeza do leitor. O apagador atua exclusivamente linha por linha com bordas arredondadas e suaves, eliminando qualquer risco de caixas brancas cobrirem o desenho, o cabelo dos personagens ou os contornos dos balões.
- **Detecção de Balões de Grito e Formatos Irregulares:** O analisador de balões agora conta com amostragem direta de luminância interna, identificando com precisão balões pontiagudos de ação/grito que antes eram ignorados pelo OCR.
- **Recuperação Precisa de Diálogos:** Ajustadas as regras de validação para recuperar frases curtas, diálogos pontuados e balões próximos, evitando que falas legítimas sejam descartadas como onomatopeias ou ruídos.

🇺🇸 **News, Improvements & Fixes (English):**
- **Brazilian Portuguese Comic AI Prompt:** Introduced a specialized colloquial pt-BR translation prompt for LLM translators. Condenses dialogues using natural Brazilian phrasing, idioms, and contractions to ensure translated text fits comfortably inside manga and comic speech bubbles.
- **Art & Balloon Contour Preservation:** Complete overhaul of reader text cleanup geometry. The eraser operates strictly on a line-by-line basis with soft rounded corners matching balloon curvature, preventing white rectangular patches from erasing character art, hair, or balloon borders.
- **Shout & Jagged Bubble Detection:** Speech bubble analyzer upgraded with interior luminance sampling, reliably recognizing jagged, spiky shout bubbles that previously failed detection.
- **Enhanced Dialogue Recovery:** Fine-tuned heuristic gates to capture short sentences, punctuated lines, and tightly grouped speech blocks, preventing valid dialogue from being misidentified as sound effects.


## 0.21.0-Y1

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Migração Completa para Novels:** O sistema de migração agora detecta, lista e permite buscar diretamente em todas as fontes e extensões de Novels instaladas, incluindo a exibição correta dos seus ícones.
- **Sistema de Raridades de Títulos RPG:** Os títulos de perfil agora possuem categorias de raridade (*Comum*, *Raro*, *Épico*, *Lendário*, *Mítico* e *Divino*) com filtros dinâmicos e cores temáticas.
- **Novo Diálogo Compacto de Títulos:** Interface de seleção de títulos redesenhada, compacta e quadrada, com filtros diretos por raridade e prévia de títulos bloqueados exibindo o nível necessário para desbloquear.
- **Internacionalização Bilíngue (PT-BR / EN):** Todos os 101 títulos RPG e suas raridades possuem tradução oficial para inglês e português.
- **Novo Rastreador Comick:** Suporte nativo ao rastreador Comick integrado ao ecossistema de rastreamento de obras.
- **Confirmação ao Desfavoritar:** Nova opção de confirmação ao remover obras dos favoritos para evitar remoções acidentais da biblioteca.
- **Novo Indicador Wavy de Downloads:** Indicador moderno com barra ondulada do Material 3 nos downloads em andamento.
- **Otimizações no Leitor e Downloader:** Cache de páginas aprimorado para carregamento mais ágil, menor uso de memória RAM e melhor gestão de disco.
- **Novas Opções de Controle:** Opção para economizar dados móveis no leitor e controle de hash de capítulos em disco.
- 💡 **Dica de Configurações:**
  - Em **Mais > Configurações > Leitor**, ative *"Carregar com antecedência apenas por Wi-Fi"* para economizar seus dados móveis.
  - Em **Mais > Configurações > Avançado**, você pode alternar *"Ativar hash do nome do capítulo"* para acelerar a indexação de downloads.

🇺🇸 **News, Improvements & Fixes (English):**
- **Full Novel Migration Support:** Migration system now discovers and allows searching across all installed novel extensions and sources, with accurate plugin icon rendering.
- **RPG Title Rarity System:** Profile titles now feature distinct rarity tiers (*Common*, *Rare*, *Epic*, *Legendary*, *Mythic*, and *Divine*) with dynamic filter chips.
- **Compact Titles Modal:** Redesigned square modal with clean layout, quick rarity navigation, and locked titles preview displaying required unlock levels.
- **Bilingual Localization (PT-BR / EN):** All 101 RPG titles and their rarities fully translated to English and Portuguese.
- **New Comick Tracker:** Native Comick tracker integration into the app tracking ecosystem.
- **Confirm Unfavorite:** Added confirmation prompt when removing entries from library favorites.
- **Material 3 Wavy Download Indicator:** Modern wavy progress indicator for active downloads.
- **Reader & Downloader Optimizations:** Enhanced page cache for faster loading, lower memory overhead, and improved disk performance.
- **New Control Settings:** Option to save mobile data while reading and storage chapter hash toggling.
- 💡 **Settings Tip:**
  - Under **More > Settings > Reader**, toggle *"Load ahead only over Wi-Fi"* to save cellular mobile data.
  - Under **More > Settings > Advanced**, you can toggle *"Enable chapter name hash"* for faster download indexing.


## 0.20.4-Y43.1

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Sistema de RPG Rebalanceado:** O Nível Máximo foi elevado de 500 para **1000**! Mais de 50 novos Títulos Épicos e Celestiais foram adicionados (incluindo *Leitor Onisciente*, *Aquele que Tudo Controla*, *Deus Supremo*). O ganho de XP foi ajustado: Ler (150 XP), Assistir (200 XP) e Baixar (50 XP)! *(💡 Dica: Ler/Assistir algo que já está baixado acumula os bônus!)*
- **Perfil Estiloso:** O seu nome de usuário na tela de perfil agora adota automaticamente as cores do título de RPG que você estiver usando!
- **Recompensa do Nível 1000:** Adicionado o gradiente definitivo em Preto e Branco para a verdadeira divindade que atingir o inalcançável Nível 1000.
- **Melhorias nas Novels:** As abas de estatísticas e o filtro de conquistas para Novels, bem como as categorias na Biblioteca, agora ficam fixas e sempre visíveis, mesmo que a sua biblioteca de Novels ainda esteja vazia.

🇺🇸 **News, Improvements & Fixes (English):**
- **RPG System Rebalanced:** Max Level has been raised from 500 to **1000**! Over 50 new Epic and Celestial Titles have been added (including *Omniscient Reader*, *Supreme God*). Base XP adjusted: Read (150 XP), Watch (200 XP), Download (50 XP)! *(💡 Tip: Reading/Watching downloaded content stacks the bonuses!)*
- **Stylish Profile:** Your username on the profile screen now automatically matches the gradient colors of your currently equipped RPG Title!
- **Level 1000 Reward:** Added the ultimate Black and White gradient for the true deity who reaches the unreachable Level 1000.
- **Novel UI Improvements:** Novel stats and achievement filters, as well as Library categories, are now permanently visible, even if your Novel library is empty.


##


## 0.20.4-Y43

🇧🇷 **Novidades, Melhorias e Correções (Português):**
- **Separação Nativa de Extensões:** Todo o sistema de extensões foi reescrito. Agora extensões de Animes, Mangás e Novels não entram mais em conflito de atualizações e possuem identificações separadas.
- **Opção de Qualidade Melhorada no Player:** O reprodutor de animes agora exibe as faixas de resoluções nativas (como 1080p, 720p) contidas no vídeo original. Elas aparecem perfeitamente integradas no visual oficial, no formato curto, na tela de Qualidades do Player.
- **Preparação para Filtro de Categorias:** Começamos a preparar as telas do aplicativo para filtrar corretamente as opções dependendo se a obra é anime, mangá ou novel, garantindo que tudo fique organizado na sua respectiva categoria.
- **Correções do Sistema:** Código limpo, erros de formatação de ações automáticas corrigidos, e melhor compatibilidade com as extensões originais do Aniyomi para que tudo rode de maneira mais leve e estável.

🇺🇸 **News, Improvements & Fixes (English):**
- **Native Extension Separation:** The entire extension system has been rewritten. Anime, Manga, and Novel extensions no longer conflict during updates and have properly separated identities.
- **Improved Player Quality Selection:** The anime player now reads and displays native video resolution tracks (such as 1080p, 720p) directly from the stream. These are perfectly integrated into the official UI with simplified names in the Quality Sheet.
- **Smart Categorization UI (WIP):** We've started laying the groundwork for library dialogs to properly filter categories depending on the media type (anime, manga, or novel) so things stay organized in their respective boundaries.
- **System Fixes:** Cleaned up code formatting, fixed automated action build errors, and improved compatibility with original Aniyomi extensions for a smoother and more stable experience.

## 0.20.4-Y42

🇧🇷 **Novidades e Correções (Português):**
- **Migração de Animes e Novels Independente:** Corrigido o erro crítico onde a tela de migração misturava as extensões. Agora o aplicativo filtra corretamente e exibe apenas extensões de animes na migração de animes, e extensões de mangás na migração de mangás (tanto na tela de seleção inicial quanto na tela de destino).
- **Navegação Inteligente no Explorar:** A aba "Explorar" agora altera seu título de forma dinâmica (ex: "Explorar Animes" ou "Explorar Mangás") dependendo da mídia selecionada no menu principal. As sub-abas também foram renomeadas e padronizadas para melhor usabilidade.
- **Correção no Carregamento de Fontes de Anime:** Ajuste no motor interno que impedia o reconhecimento de fontes de animes e novels como fontes online nativas. Isso resolve listas vazias e estabiliza o cache de downloads e migração.
- 💡 **Dica:** Para alternar entre as telas de Mangás, Animes e Novels, basta tocar no símbolo/ícone localizado no canto superior esquerdo do aplicativo!

🇺🇸 **Highlights & Fixes (English):**
- **Independent Anime & Novel Migration:** Fixed a critical bug where the migration screen mixed extensions. The app now correctly filters and displays only anime extensions for anime migration, and manga extensions for manga migration (both in the source selection and target selection screens).
- **Smart Explore Navigation:** The "Explore" tab now dynamically updates its title (e.g., "Explore Anime" or "Explore Manga") based on the media selected in the main menu. Sub-tabs were also unified and standardized for a smoother experience.
- **Anime Source Loading Fix:** Fixed an internal engine issue that prevented anime and novel sources from being recognized as native online sources. This resolves empty lists and stabilizes the download cache and migration target features.
- 💡 **Tip:** To switch between Manga, Anime, and Novel screens, simply tap the symbol/icon located in the top-left corner of the app!

## 0.20.4-Y41

🇧🇷 **Novidades e Aprimoramentos (Português):**
- **Suporte Nativo a Animes (Player MPV Integrado):** O Yomotsu agora é uma central completa de mangás, novels e animes! Assista a episódios com o reprodutor nativo MPV de alto desempenho com aceleração por hardware, suporte a múltiplas qualidades de vídeo, faixas de áudio e legendas.
- **Gerenciador de Downloads de Animes:** Baixe episódios completos diretamente pelo aplicativo para assistir offline onde estiver, com controle dedicado de fila e notificações de progresso.
- **Extensões de Animes Privadas:** Aba exclusiva de Fontes e Extensões para Animes no Explorar (base Anikku/Aniyomi), com instalação interna e privada sem necessidade de permissões perigosas no Android.
- **Perfil Yomotsu Repaginado e Melhorado:**
  - **20 Novos Avatares de Personagens de Animes:** Galeria de fotos de perfil com retratos oficiais em alta resolução (512x512) perfeitamente enquadrados para círculos (Sung Jin-woo, Gojo, Sukuna, Luffy, Zoro, Tanjiro, Nezuko, Naruto, Ichigo, Saitama, Eren, Levi, Frieren, Anya, Killua, Goku, Guts, Rimuru, Megumin, Alucard e Yomotsu Original).
  - **20 Banners Exclusivos (12 Cenários Autênticos + 8 Gradientes):** 12 paisagens cinematográficas de anime fiéis e de tirar o fôlego (Santuário Malevolente de Sukuna, Castelo Infinito de Demon Slayer, Thousand Sunny em mar aberto, Vale do Fim com as estátuas colossais, Vila da Folha com os rostos dos Hokages, Cometa Tiamat de Your Name, Céu de Tóquio, Portão das Sombras de Solo Leveling, Colina das Flores de Frieren, Muralha de Shinganshina, Trilhos no Mar de Chihiro e Jardim Secreto de Howl), além de 8 gradientes abstratos minimalistas.
  - **Bordas Dinâmicas de Rank:** Molduras de avatar exclusivas, incluindo o Rank Dinâmico que evolui e reflete a cor da sua patente e nível de leitura no Yomotsu.
  - **Métricas Completas de Leitura e Trackers:** Painel com estatísticas de capítulos lidos, episódios assistidos, tempo total dedicado (lendo e assistindo), mangás e animes salvos offline, obras concluídas e integração com serviços de rastreamento (AniList, MyAnimeList, Kitsu, etc.) exibindo itens monitorados e nota média universal (0-10 estrelas).
  - **42 Conquistas de Anime:** Desafios e conquistas temáticas exclusivas para desbloquear enquanto você consome seus mangás, novels e animes favoritos.
- **Internacionalização e Estabilidade:** Localização completa em Português do Brasil, Inglês e Espanhol, total compatibilidade com Android 15 e correções de inicialização e bibliotecas nativas C++.

🇺🇸 **Highlights & Improvements (English):**
- **Native Anime Support (Integrated MPV Player):** Yomotsu is now an all-in-one hub for manga, light novels, and anime! Watch episodes with high-performance MPV hardware acceleration, video quality selectors, multiple audio tracks, and subtitles.
- **Anime Download Manager:** Download full episodes directly within the app for offline viewing anywhere, featuring dedicated queue controls and background progress notifications.
- **Private Anime Extensions:** Dedicated Anime Sources and Extensions tab in Explore (powered by Anikku/Aniyomi ecosystem), featuring private internal installation without requiring invasive Android package installer permissions.
- **Revamped & Enhanced Yomotsu Profile:**
  - **20 New Anime Character Avatars:** High-definition character portraits (512x512) framed perfectly for circular profile pictures (Sung Jin-woo, Gojo, Sukuna, Luffy, Zoro, Tanjiro, Nezuko, Naruto, Ichigo, Saitama, Eren, Levi, Frieren, Anya, Killua, Goku, Guts, Rimuru, Megumin, Alucard, and Yomotsu Original).
  - **20 Exclusive Banners (12 Authentic Anime Landscapes + 8 Gradients):** 12 breathtaking widescreen anime landscapes (Sukuna's Malevolent Shrine, Demon Slayer's Infinity Castle, Thousand Sunny sailing the grand ocean, Valley of the End monumental statues, Hidden Leaf Village Hokage rock, Your Name's Tiamat Comet, Tokyo Sky, Solo Leveling's Shadow Gate, Frieren's Flower Hill, Wall Maria Shinganshina, Spirited Away Sea Train, and Howl's Secret Garden), alongside 8 minimalist high-contrast gradients.
  - **Dynamic Rank Borders:** Exclusive avatar borders, including a Dynamic Rank border that automatically shifts colors reflecting your current reading rank and progression in Yomotsu.
  - **Full Reading Metrics & Tracker Integration:** Comprehensive profile dashboard showing chapters read, episodes watched, total time spent reading & watching, offline downloaded titles, completed library entries, and full tracker sync (AniList, MyAnimeList, Kitsu, etc.) with tracked title counts and universal average score (0-10 stars).
  - **42 Anime Achievements:** Themed challenges and achievements to unlock as you read manga/novels and watch anime.
- **Localization & Stability:** Full multilingual localization across Brazilian Portuguese, English, and Spanish, Android 15 compatibility enhancements, and native C++ runtime fixes.

## 0.20.4-Y40

🇧🇷 **Novidades e Aprimoramentos (Português):**
- **Narração Neural de Novels (Edge TTS Instantâneo):** Adicionada narração com vozes neurais ultra-realistas (Francisca, Thalita e Antonio). Inclui inicialização instantânea da fala em menos de meio segundo, reprodução contínua em segundo plano (com tela apagada) e seletor rápido de voz e velocidade diretamente no leitor.
- **Limpeza Inteligente de Narração:** O sanitizador de texto remove automaticamente notas de tradução (`[NT: ...]`), divisores decorativos e símbolos repetidos para uma leitura fluida e natural.
- **Inpainting Neural de Alta Precisão (AOT-GAN):** Integração do motor AOT-GAN com aceleração nativa via NCNN C++, permitindo reconstrução de fundo sem rebarbas ou borrões em páginas de mangás e manhwas.
- **Tradução Mais Rápida e Resiliente:** Processamento assíncrono em pipeline para capítulos longos, reparo automático de respostas JSON de LLMs e correção pós-edição para português do Brasil em traduções via Gemini e OpenRouter.

🇺🇸 **Highlights & Improvements (English):**
- **Neural Novel Narration (Instant Edge TTS):** Added ultra-realistic studio voices (Francisca, Thalita, and Antonio) with sub-second instant speech start, seamless background playback with screen off, and a quick voice/speed selector in the novel reader bar.
- **Smart Speech Sanitizer:** Automatically filters translator notes (`[NT: ...]`), decorative dividers, and repeated punctuation marks for an uninterrupted storytelling experience.
- **High-Precision Neural Inpainting (AOT-GAN):** Integrated offline AOT-GAN neural reconstruction powered by native NCNN C++, delivering clean background restores behind erased speech bubbles without artifacts.
- **Faster, Resilient Translation:** Async pipeline dispatch for long chapters, automated LLM JSON syntax repair, and natural Brazilian Portuguese post-editing for Gemini and OpenRouter engines.

## 0.20.4-Y39

🇧🇷 **Novidades e Correções (Português):**
- **Tradução em Lotes Inteligentes (OpenRouter):** Para evitar congelamentos e erros de tempo limite (timeout) em capítulos gigantes, o OpenRouter agora processa o capítulo traduzindo em lotes rápidos de 10 páginas.
- **Encaixe Perfeito de Texto:** A hifenização automática (quebra de sílabas) foi ativada e a IA recebeu regras rígidas de concisão. Textos longos agora cabem melhor nos balões e usam fontes muito maiores e agradáveis de ler.
- **Limpeza de Balões Definitiva:** Aumentamos milimetricamente a margem da borracha de limpeza. Agora o aplicativo engole as últimas sombras do inglês sem morder as bordas dos balões.
- **Fim da Mescla de Balões Separados:** O agrupador do PaddleOCR foi ajustado para parar de "colar" textos de balões diferentes. As frases não vão mais aparecer vazando no espaço vazio entre dois balões.
- **Leitor de Novels Turbo & Cache:** A tradução das Novels (via Google Translate) agora agrupa blocos de 3.000 letras por vez (eliminando lentidão) e salva offline no celular! Fechar e abrir o app depois terá carregamento instantâneo.
- **Novels agora geram Histórico e Tracking:** O Leitor de Novels agora salva a leitura no "Continuar Lendo" e sincroniza o seu progresso automaticamente com o MyAnimeList/Anilist!
- **Leitor de Novel Preciso:** Corrigido o bug do Scroll Infinito. O capítulo seguinte só será marcado como lido quando seu título realmente chegar no topo da tela.

🇺🇸 **New Features & Fixes (English):**
- **Smart Batch Translation (OpenRouter):** To prevent freezing and timeout errors on massive chapters, OpenRouter now translates chapters in lightning-fast 10-page batches.
- **Perfect Text Fitting:** Auto-hyphenation is now enabled, and the AI was strictly prompted for conciseness. Long translated texts now fit beautifully into speech bubbles using much larger, readable fonts.
- **Definitive Bubble Cleanup:** We slightly increased the eraser's padding margin. The app now swallows those last lingering shadows of original English text without chewing into the bubble borders.
- **No More Merged Bubbles:** The PaddleOCR grouper was tweaked so it no longer wrongly glues text from separate bubbles. Translated dialogue will no longer float weirdly in the empty space between bubbles.
- **Turbo Novel Reader & Offline Caching:** Novel translation (via Google Translate) now processes massive 3,000-character chunks at once (fixing sluggishness) and saves them to local storage! Reopening the app later will load the novel instantly offline.
- **Novel History & Tracking Integration:** The Novel Reader finally registers read chapters in your History tab and automatically syncs your progress with MyAnimeList/Anilist!
- **Precise Mark-as-Read for Novels:** Fixed the Infinite Scroll bug. The next chapter will only be marked as read when its title actually touches the top of the screen.

## 0.20.4-Y36
**🚀 Mega Atualização de Performance e Tradução:**
- **PaddleOCR Turbinado e Sem Fechamentos (Otimização de RAM):** O motor de leitura agora consome METADE da memória RAM! Ler páginas longas de Webtoons não vai mais fazer o aplicativo fechar sozinho "do nada". O PaddleOCR é oficialmente o Leitor definitivo do app.
- **Leitura Lisa como Manteiga (Otimização de Zoom):** Transferimos a renderização dos balões traduzidos para a Placa de Vídeo (GPU) do celular. Agora você pode dar zoom-in, rolar e navegar nas páginas sem o aplicativo dar aquelas engasgadas chatas.
- **Fim das Rebarbas em Inglês:** A máscara (borracha) de limpeza do app ficou mais inteligente. Ela agora usa dilatação dinâmica para "engolir" completamente as sujeirinhas e bordas do texto original que antes ficavam vazando por trás da tradução.
- **Diagnóstico Transparente:** Antes, se a IA se recusasse a traduzir por causa de linguagem pesada, o app apenas dizia "Resposta Inválida". Agora nós escancaramos o erro mostrando o texto exato do bloqueio, revelando a verdadeira causa da falha.
- **Reconexão Automática Blindada:** A internet oscilou ou o servidor engasgou? O Yomotsu agora possui um sistema de *Retrys* que tenta reconectar sozinho, garantindo que nenhum balão fique para trás.

**💡 Dica da Comunidade:**
- Para aproveitar o PaddleOCR ao máximo e ler conteúdos com ação pesada ou conteúdo sensível (+18) sem tomar bloqueio do Google, recomendamos alterar o Motor de Tradução para o **OpenRouter** e usar IAs sem filtros (como Llama 3.3 ou Qwen 2.5)!

## 0.20.4-Y35
**✨ Novos Recursos:**
- **Sistema de Insígnias Transparente:** Substituição dos antigos rótulos de texto opacos por insígnias minimalistas com fundo transparente. O design foi redesenhado para garantir total destaque às capas dos mangás.
- **Identificação Gráfica Inteligente:** Implementação de um novo sistema automático que exibe o ícone nativo da extensão em alta resolução, acompanhado dinamicamente da bandeira do idioma correspondente em Emoji. (Ativado por padrão para todos os usuários).
- **Expansão do Catálogo de Temas:** Lançamento de 5 novos perfis de cores exclusivos e minimalistas para a interface do aplicativo (Onyx, Neon, Twilight, Orchid, Autumn).

**🛠️ Correções e Aprimoramentos:**
- **Refinamento Visual:** Ajuste na tabela de cores e contraste dos temas clássicos do aplicativo, alinhando-os perfeitamente com a nova diretriz de design.
- **Preto AMOLED:** Fundo da tela de carregamento (Splash Screen) em modo noturno agora utiliza a cor preta absoluta (pixels desligados) para telas OLED.
- **Estabilidade:** Aprimoramento no carregamento da interface da biblioteca e correções relacionadas à busca de metadados de fontes.

## 0.20.4-Y34
- **Repaginada Minimalista:** Atualização visual completa focada em leveza e imersão.
- **Lineless UI:** Remoção das linhas separadoras (dividers) nos menus, painéis e configurações, oferecendo uma rolagem contínua e imersiva para o tema escuro.
- **Abas "Pílula":** As abas tradicionais da biblioteca e de categorias foram substituídas por um indicador oval moderno no estilo Material You, removendo as linhas sublinhadas.
- **Grid Otimizado:** Capas na biblioteca agora possuem bordas arredondadas (12.dp) e os crachás de capítulos novos ganharam formato suave, com maior respiro entre as obras.
- **Navegação Premium:** Remoção dos textos de categorias inativas na barra de navegação inferior.
- **Ícone Adaptável:** Fim do fundo branco no ícone do aplicativo! O ícone agora é 100% nativo e se adapta à tela inicial preenchendo a forma com o fundo escuro do próprio logo.

## 0.20.4-Y29
- Correção definitiva do backup manual gerando arquivo vazio (0B): o botão "Criar" agora salva o backup compactado (.tachibk completo) diretamente na pasta padrão do aplicativo (/Yomotsu/autobackup/), usando a mesma rota confiável do backup automático.
- Adicionado botão de pasta no topo para exportação opcional com suporte unificado a diretórios e documentos SAF.
- Validação tolerante a falhas que previne exclusão indevida de backups já gravados.

## 0.20.4-Y28
- Adicionada barra de busca e pesquisa por título no Gerenciador da Nuvem Telegram para localizar obras rapidamente.
- Corrigido o erro na criação de backup manual que gerava arquivos zerados (0B) em aparelhos Samsung e outras marcas devido a restrições de permissão do sistema (SAF).
- Gravação direta e descarga forçada de dados no armazenamento ao gerar backups.

## 0.20.4-Y27
- Sincronização inteligente não destrutiva da Nuvem do Telegram, removendo apenas capítulos efetivamente apagados no grupo.
- Eliminação de deadlock de índice e prevenção de vazamento de arquivos temporários de cache.

## 0.20.4-Y23
- Suporte oficial completo a Light Novels com motor QuickJS e plugins LNReader.
- Nova aba "Fontes LN" na tela Explorar para navegar, instalar e atualizar extensões de novel.
- Leitor exclusivo de novels com rolagem infinita contínua (estilo manhwa) e leitura imersiva.
- Temas de leitura personalizados para novels: Sistema, Claro, Sépia e Preto Puro (AMOLED), além de ajuste de tamanho de fonte e formatação limpa de texto.
- Tradução de capítulos de novel em tempo real com o motor Google Tradutor, totalmente independente da tradução de mangás e manhwas.
- Download de capítulos de novel para leitura offline integrado diretamente à tela de detalhes da obra.
- Retomada inteligente de leitura da novel exatamente no primeiro capítulo não lido e marcação de leitura automática conforme a rolagem.
- Interface limpa e refinada: as ferramentas de OCR e tradução de balões de imagens foram restritas exclusivamente a mangás e manhwas, deixando a experiência de leitura de novels fluida e natural.

## 0.20.4-Y19
- Adicionado o detector experimental DBNet como opção desativada por padrão para aparelhos ARM64 e textos em inglês.
- O fluxo híbrido usa o DBNet para detectar e agrupar linhas, o ML Kit para reconhecer a página inteira uma vez e a associação geométrica para formar regiões coerentes antes da tradução.
- A máscara DBNet limpa somente as regiões associadas e traduzidas, com recorte e refinamento para remover melhor o texto sem preencher áreas sólidas indevidas.
- Falhas, resultados inválidos ou associações ambíguas retornam a página inteira com segurança ao OCR selecionado, sem misturar resultados parciais.
- O detector roda em processo separado para proteger o leitor contra falhas nativas.
- O modelo DBNet de aproximadamente 153 MB permanece fora do APK, é validado por SHA-256 e só exibe o aviso de download quando algum arquivo realmente precisa ser baixado.

## 0.20.4-Y17
- Melhorado o encaixe das traduções dentro da região segura dos balões, incluindo formatos ovais e arredondados.
- Melhorada a separação entre balões vizinhos para evitar a união indevida e a sobreposição de falas.
- Corrigido o agrupamento de parágrafos com várias linhas e fragmentos curtos da mesma fala.
- Melhorada a limpeza do texto original, preservando os contornos dos balões e os desenhos ao redor.
- Corrigida a escolha da cor de limpeza que podia criar faixas pretas dentro de balões claros em páginas escuras.
- Ajuste automático do tamanho da fonte mais consistente, aproveitando o espaço útil de cada balão.
- Gemini com comunicação REST, limite de 30 segundos e mensagens de erro HTTP mais claras, sem repetição automática de requisições.

## 0.20.4-Y16
- Renovadas as opções de fonte da tradução, mantendo Anime Ace como padrão e com migração automática da opção antiga.
- Adicionado auto-scroll ajustável nos modos Webtoon e Vertical contínuo.
- Ao ativar o auto-scroll, os controles do leitor são ocultados automaticamente; ao tocar na tela, a rolagem é pausada e os controles podem voltar a aparecer normalmente.

## 0.20.4-Y16-test1
- Renovadas as opções de fonte da tradução, com Anime Ace como padrão e migração automática da opção antiga.
- Adicionado auto-scroll ajustável nos modos Webtoon e Vertical contínuo, pausado ao primeiro toque.
- A tela do mangá e as barras do leitor agora usam uma cor de destaque extraída da capa, sem alterar as páginas ou os balões traduzidos.

## 0.20.4-Y15
- Adicionada tradução automática configurável individualmente em cada obra.
- Adicionado botão para traduzir manualmente os capítulos já baixados.
- Adicionado motor de tradução reserva quando o principal não consegue concluir a tradução.
- Downloads e arquivos temporários da tradução não aparecem mais na Galeria do celular.

## 0.20.4-Y14
- Corrigidos espaços invisíveis que permaneciam entre trechos traduzidos pelo PaddleOCR.
- Frases completas separadas pelo OCR agora podem compartilhar o mesmo balão quando a geometria da imagem confirma que pertencem à mesma fala.
- Balões próximos continuam separados para evitar a união indevida de diálogos diferentes.

## 0.20.4-Y13.1
- PaddleOCR usa o modelo oficial inglês PP-OCRv5 mobile e agora limita o detector a uma resolução adequada para celular, acelerando bastante a tradução de capítulos.
- Falas de larguras parecidas continuam agrupadas internamente, com a ordem original restaurada antes da tradução.
- ML Kit, limpeza de balões, agrupamento, renderização, memória, cache, glossário e Google Tradutor permanecem iguais à Y13.

## 0.20.4-Y13
- Adicionado o PaddleOCR como alternativa ao ML Kit, mantendo o Google Tradutor, o cache, a memória e as opções existentes.
- Melhorado o agrupamento de linhas próximas de uma mesma fala no PaddleOCR.
- Removida a hifenização automática: as linhas agora quebram apenas entre palavras.
- A limpeza dos balões usa cantos arredondados para evitar abas brancas laterais.
- Corrigida a detecção de balões circulares grandes com pouco texto, comum em pensamentos e narrações; painéis largos continuam excluídos.

## 0.20.4-Y13-test8
- Corrigida a detecção de balões circulares grandes com pouco texto, comum em pensamentos e narrações.
- Painéis largos continuam fora da detecção para não receber tradução como se fossem balões.

## 0.20.4-Y13-test3
- PaddleOCR volta a reunir linhas próximas da mesma fala quando a primeira linha ainda não terminou a frase.
- O texto traduzido não recebe mais hifenização automática dentro dos balões.
- A limpeza de balões detectados usa cantos arredondados para evitar abas brancas laterais.

## 0.20.4-Y12
- O glossário agora aceita vários termos de uma vez e diferencia termos, nomes, títulos e técnicas.
- Nomes e outros itens protegidos são preservados também no ML Kit e no Google Tradutor.
- Correções manuais passam a ser aprendidas por obra e reaproveitadas nos capítulos seguintes.
- Glossário, memória e cache usam uma estrutura versionada, preparada para futura importação, exportação e backup.
- A tradução funciona em primeiro plano e mostra capítulo, página e etapa atual na notificação.
- Filas grandes continuam capítulo a capítulo, inclusive quando muitos downloads são solicitados de uma vez.
- A exportação experimental de CBZ traduzido foi removida; a tradução no leitor e o JSON editável continuam disponíveis.

## 0.20.4-Y11
- Reforçada a segurança da atualização por cima da Y10.1, preservando pacote e assinatura do aplicativo.
- Removido o último funding herdado do Mihon e isolado o atualizador nos canais do Yomotsu.
- Adicionados testes obrigatórios de regressão e validação da assinatura antes de disponibilizar novos APKs.
- Falas que claramente continuarem em inglês recebem uma segunda tentativa automática; se ainda falharem, o original permanece visível para correção manual.
- Traduções longas passam a usar um modo de encaixe seguro, com mais espaço útil e redução adicional da fonte somente quando necessário.

## 0.20.4-Y10
- Melhorada a detecção e a organização das falas para traduzir mais textos sem separar frases relacionadas.
- Ajustados o tamanho das páginas, o encaixe, a centralização e o tamanho das traduções nos balões.
- Adicionada edição por toque longo: traduções prontas podem ser corrigidas e textos restantes em inglês podem ser traduzidos manualmente.
- O texto original em inglês só é coberto depois que a tradução manual é salva.
- Corrigidos os botões Salvar e Retraduzir do editor e publicados os links de ajuda e privacidade.

## 0.20.4-Y9.1
- Adicionada uma margem interna segura para manter a tradução dentro dos balões arredondados.
- Reduzido o tamanho do texto quando necessário, sem cortar linhas que não cabem.
- Removida a hifenização automática que separava palavras no meio.
- Capítulos já traduzidos pela primeira Y9 recebem o encaixe seguro sem apagar a tradução.

## 0.20.4-Y9
- Limpeza ampliada e sem rotação para apagar melhor o texto original dos balões.
- Detecção do espaço claro ao redor do texto para aproveitar melhor o interior do balão.
- Tamanho, quebra de linha, alinhamento e centralização da tradução ajustados automaticamente.
- Compatibilidade mantida com capítulos traduzidos em versões anteriores.

## 0.20.4-Y8
- Adicionada continuidade entre os diálogos durante a tradução.
- Gemini e OpenRouter agora consideram o contexto das falas anteriores.
- Melhorada a consistência de nomes, termos e pronomes ao longo do capítulo.
- Cache e glossário continuam sendo respeitados durante a tradução contextual.

## 0.20.4-Y7
- Adicionado cache inteligente e persistente de traduções por obra e idioma.
- Traduções já conhecidas podem ser reutilizadas sem traduzir novamente.
- Cache integrado ao DeepL, Google Translate, ML Kit e Gemini com preservação de contexto.
- Melhorada a prioridade do glossário para respeitar termos salvos mesmo com diferenças de maiúsculas e pontuação.
- Mantida a tradução contextual quando há conteúdo novo para evitar perda de qualidade.

## 0.20.4-Y6
- Adicionada memória de tradução persistente.
- Adicionado glossário de tradução por obra.
- Glossário integrado aos tradutores disponíveis no Yomotsu.
- Melhorada a consistência das traduções de nomes e termos recorrentes.

## 0.20.4-Y5
- Adicionado o DeepL como opção de tradução.
- Incluído suporte às APIs Free e Pro por chave configurada pelo usuário.

<!-- Adicione novas versões acima desta linha no formato:
## 0.20.4-Y10
- Primeira novidade.
- Segunda novidade.
-->

## 0.20.4-Y33
- **Novo Domínio Oficial:** Todos os links internos do aplicativo (Ajuda, Privacidade, Guias) foram atualizados para apontar para o novo site profissional: yomotsu-app.github.io.

## 0.20.4-Y32
- **Correção de Links:** Corrigido o erro 404 ao tentar abrir a Política de Privacidade e a Ajuda de dentro do aplicativo (links agora apontam para o novo repositório Yomotsu-Oficial).
- **Sistema de Progressão:** (Herdado da Y31) Adicionado Perfil interativo com Sistema de Níveis, XP (ganho ao ler e baixar capítulos), 100 conquistas únicas, títulos equipáveis e cache permanente para Avatares e Banners.

## 0.20.4-Y31
- **Sistema de Progressão:** Adicionado um Perfil interativo com Sistema de Níveis e XP (ganho ao ler e baixar capítulos).
- **Conquistas e Troféus:** 100 conquistas únicas categorizadas em Bronze, Prata, Ouro e Rubi baseadas no histórico do leitor.
- **Títulos Equipáveis:** Desbloqueie títulos sombrios e equipe-os no seu perfil conforme sobe de nível.
- **Identidade e Imagens:** Troque seu Nickname, escolha um Avatar e edite o Banner do perfil com cache permanente no app.
- **Notificações:** Alertas e notificações nativas do Android ao desbloquear conquistas durante leituras ou em segundo plano.

## 0.20.4-Y30
- **Nova Funcionalidade:** Introdução da **Biblioteca Telegram**, permitindo que o Yomotsu use a Nuvem do Telegram como fonte ilimitada, privada e gratuita para armazenamento e leitura de obras, integrando com o Leitor Contínuo.
- **Melhoria:** Correção da navegação inter-capítulos da Nuvem Telegram, separando o cache de descompressão utilizando hashes individuais, resolvendo bugs de mesclagem de páginas e imagens.
- **Integração:** Adicionado botão de Sincronização na interface que varre o canal automaticamente detectando exclusões feitas fora do Yomotsu.
- **Fix:** Oculta nome de pacotes (`eu.kanade...`) na tela de detalhes da Biblioteca Telegram tornando a apresentação idêntica às Extensões Nativas.
