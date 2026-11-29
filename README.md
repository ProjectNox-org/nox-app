<p align="center">
  <img src="https://raw.githubusercontent.com/ProjectNox-org/.github/main/assets/brand/nox-emblem.webp" alt="Emblema oficial do Project Nox" width="96" />
</p>

<h1 align="center">Project Nox · Nox</h1>

<p align="center">
  Leitor unificado de <strong>mangá, anime e light novel</strong> para Android.
</p>

<p align="center">
  <strong>Distribuição oficial 100% gratuita</strong> · Não pague por instalações ou atualizações oferecidas como serviço oficial do projeto.
</p>

## O que é o Nox

O Nox reúne os três ecossistemas em um único aplicativo, cada um com sua própria aba, biblioteca e leitor:

- **Mangá** — extensões no formato Mihon/Tachiyomi (catálogo Keiyoushi e compatíveis), com leitor paginado, webtoon e downloads.
- **Anime** — extensões no formato Aniyomi/Yūzōnō, com player MPV nativo, seleção de qualidade/faixas, downloads e Google Cast.
- **Light novel** — plugins no formato LNReader, com leitor dedicado, TTS, importação de EPUB e catálogo de plugins do Project Nox.

Ele é construído sobre o [**Yomotsu**](https://github.com/kiritsuguxs/yomotsu), que por sua vez reúne o [**Mihon**](https://github.com/mihonapp/mihon), o [**Aniyomi**](https://github.com/aniyomiorg/aniyomi) e o leitor de novels em uma base única.

## Como instalar

1. Baixe o APK mais recente em [**Releases**](https://github.com/ProjectNox-org/nox-app/releases).
2. No Android, permita a instalação de apps de fontes desconhecidas para o navegador ou gerenciador de arquivos usado.
3. Instale e abra o Nox. Requer **Android 8.0 ou superior**.

> **Atualizações:** mantenha a mesma assinatura entre versões. Se o aplicativo foi instalado a partir de um APK de teste com outra chave, desinstale antes de instalar a versão oficial.

## Catálogos já incluídos

Na primeira execução o Nox registra automaticamente os três catálogos oficiais do Project Nox, no formato mais recente de cada ecossistema:

| Mídia | Catálogo | Formato |
| --- | --- | --- |
| Mangá | [`manga-extensoes`](https://github.com/ProjectNox-org/manga-extensoes) | `index.pb` (store v2) |
| Anime | [`anime-extensoes`](https://github.com/ProjectNox-org/anime-extensoes) | `index.pb` (store v2) |
| Novel | [`novel-extensoes`](https://github.com/ProjectNox-org/novel-extensoes) | `plugins.min.json` (LNReader) |

Adicionar o catálogo **não instala nenhuma fonte**. Você escolhe o que instalar em **Navegar → Extensões** (ou **Extensões de Anime** / **Novels**, conforme a mídia). Os catálogos podem ser removidos ou substituídos em **Mais → Configurações → Navegar → Lojas de extensões**.

## Recursos

- Biblioteca e busca separadas por **mangá, anime e novel**.
- Extensões instaladas por mídia, com atualização e repositórios gerenciáveis.
- Player **MPV** com seleção de qualidade, faixas de áudio e legendas; downloads para assistir offline.
- Leitor de novel com tipografia ajustável, TTS e exportação/importação de EPUB.
- Trackers (AniList, MyAnimeList, Kitsu, MangaUpdates, Shikimori, Bangumi e outros).
- Backup local, restauração e agrupamento de obras de várias fontes.
- **Sincronização de biblioteca via WebDAV** (Nextcloud, ownCloud, Synology): progresso, capítulos lidos, categorias, tracking e catálogos, com merge sem perder leitura. Google Drive e SyncYomi virão na mesma interface.
- Temas claros/escuros, Material 3 e suporte a Android TV.

## Compilando

Requisitos: **JDK 21**, **Android SDK 37**, **NDK 28.2.13676358** e **CMake 3.22.1**.

```sh
git clone https://github.com/ProjectNox-org/nox-app.git
cd nox-app
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew :app:assembleDebug
```

Para gerar um APK de release assinado, configure `storeFile`, `storePassword`, `keyAlias` e `keyPassword` em `local.properties` (ou nas variáveis equivalentes) e rode `./gradlew assembleRelease -Penable-updater`.

## Suporte e Issues

Encontrou um erro no aplicativo ou quer sugerir uma melhoria?

- [**Reportar um problema**](https://github.com/ProjectNox-org/nox-app/issues/new?template=01_bug_report.yml) *(também acessível no app em **Mais → Sobre → Reportar um problema**)*
- [**Sugerir uma melhoria**](https://github.com/ProjectNox-org/nox-app/issues/new?template=02_improvement.yml) *(também acessível no app em **Mais → Sobre → Sugerir uma melhoria**)*
- **Problemas ou pedidos de fontes/extensões:** utilize [**`ProjectNox-org/project-nox-requests`**](https://github.com/ProjectNox-org/project-nox-requests).

Consulte também a [auditoria técnica e roteiro de evolução](./docs/PROJECT_NOX_AUDIT.md).

## Projetos relacionados

- [**Project Nox · Extensões de Mangá**](https://github.com/ProjectNox-org/manga-extensoes) — catálogo oficial para Mihon e forks.
- [**Project Nox · Extensões de Anime**](https://github.com/ProjectNox-org/anime-extensoes) — catálogo oficial para Aniyomi e forks.
- [**Project Nox · Extensões de Novels**](https://github.com/ProjectNox-org/novel-extensoes) — catálogo oficial de plugins LNReader.
- [**Project Nox · Pedidos**](https://github.com/ProjectNox-org/project-nox-requests) — pedidos de fontes e relatos de problemas.

## Créditos

- **Yomotsu** ([@kiritsuguxs](https://github.com/kiritsuguxs)) — base unificada de mangá, anime e novel sobre a qual o Nox é construído.
- **Mihon / Tachiyomi** e **Aniyomi** — ecossistemas de extensões, leitor e player que originaram a arquitetura.
- **Keiyoushi**, **LNReader** e demais colaboradores históricos do ecossistema open-source.
- **Project Nox** — identidade visual, catálogos e manutenção deste fork.

## Licenciamento e informações legais

- **Licença:** o Nox é distribuído sob a **Apache License 2.0** (`Apache-2.0`), preservando os copyrights e licenças originais do Mihon, Aniyomi, Yomotsu e demais componentes incorporados. Consulte [`LICENSE`](LICENSE) e [`NOTICE`](NOTICE).
- **Conteúdo de terceiros:** o Nox é apenas software livre de integração. Não hospeda, distribui nem armazena conteúdo; cada extensão conecta o aplicativo diretamente aos sites públicos escolhidos pelo usuário.
- **Marca:** a licença de software não autoriza o uso dos nomes ou marcas "Project Nox", "Nox", "Yomotsu", "Mihon" ou de terceiros para sugerir endosso oficial.
- **Gratuidade:** o Project Nox distribui oficialmente o aplicativo e seus catálogos de forma gratuita.

```text
Copyright (C) 2026 Project Nox Contributors
Copyright (C) 2024 The Mihon Open Source Project
Copyright (C) 2024 The Aniyomi Open Source Project
Copyright (C) 2026 Yomotsu Contributors
```
