# Identidade Visual do Project Nox App

Os ativos desta pasta foram derivados diretamente da identidade oficial da organização em [`ProjectNox-org/.github/assets/brand/`](https://github.com/ProjectNox-org/.github/tree/main/assets/brand):

- `nox-emblem.webp` — Emblema oficial Ômega dourado com transparência (`280 × 280 px`, SHA-256 `afa76b5f507bbcf4e2978717badf1863280dc08a38479030ebf9b1671d733555`).
- `nox-avatar.png` — Avatar cósmico quadrado oficial (`512 × 512 px`), base para `ic_launcher.png`, `ic_launcher_round.png` e `drawable-nodpi/ic_nox_logo.png`.
- `nox-banner.png` — Banner oficial (`1920 × 1080 px`) usado na apresentação do projeto.
- `app/src/main/res/drawable/ic_nox.xml` — Vetor monocromático (`#FFFFFFFF`) derivado do contorno alfa de `nox-emblem.webp` para barra de notificações e ícones temáticos do Android 13+.
- `app/src/main/res/drawable/ic_nox_splash.xml` + `drawable-nodpi/ic_nox_splash_emblem.png` — Tela de abertura sobre fundo cósmico (`#090610`).

## Pendências para reformulação comercial definitiva

Quando o nome comercial e a direção artística finais do aplicativo forem definidos, permanecerão pendentes de produção dedicada:

1. Nome comercial final e tipografia/wordmark própria.
2. Feature graphic (`1024 × 500`) e screenshots reais do aplicativo reestilizado em telas móveis.
3. Paleta de tema própria no Material 3 (substituindo tokens internos herdados de tema padrão).
4. Pacote definitivo de assinatura (`keystore`) armazenado em GitHub Actions Secrets exclusivos da organização.
