# Política de Segurança / Security Policy — Project Nox App

## Relato de vulnerabilidades / Reporting a Vulnerability

🇧🇷 Se você identificar uma vulnerabilidade de segurança neste repositório, **não abra uma issue pública**. Utilize o canal privado do GitHub (*Private Vulnerability Reporting*) na aba **Security → Advisories** de [`ProjectNox-org/project-nox-app`](https://github.com/ProjectNox-org/project-nox-app/security/advisories) com detalhes suficientes para reprodução e avaliação do impacto.

🇺🇸 If you discover a security vulnerability in this repository, **please do not open a public issue**. Submit a confidential report through GitHub Private Vulnerability Reporting under **Security → Advisories** at [`ProjectNox-org/project-nox-app`](https://github.com/ProjectNox-org/project-nox-app/security/advisories) with reproduction details and impact notes.

## Escopo e análises automatizadas / Automated Security Checks

- **Análise estática (CodeQL):** executada em pushes para `main`, Pull Requests e agendamento semanal para `java-kotlin`, `c-cpp`, `javascript-typescript` e `actions`.
- **Alertas de dependências:** monitorados via Dependabot.
- **Proteção contra segredos:** Secret Scanning e Push Protection ativos no repositório.
