package eu.kanade.translation.api

enum class ApiProviderKind {
    OCR,
    TRANSLATOR,
}

data class ApiProviderGuide(
    val providerId: String,
    val title: String,
    val kind: ApiProviderKind,
    val portalUrl: String,
    val freeTierSummary: String,
    val privacyAndCostNote: String,
    val requiresApiKey: Boolean = true,
    val requiresEndpoint: Boolean = false,
    val requiresRegion: Boolean = false,
    val supportsModelSelection: Boolean = false,
    val defaultEndpoint: String = "",
    val defaultModel: String = "",
    val defaultRegion: String = "",
    val tutorialSteps: List<String>,
    val troubleshootingTips: List<String>,
)

/**
 * Built-in documentation, free-tier notes, and step-by-step setup guides surfaced via `(?)`
 * tutorial buttons for every online OCR and Translator provider in Nox AutoTranslate.
 */
object ApiProviderMetadata {

    const val PROVIDER_OCR_SPACE = "ocr_space"
    const val PROVIDER_OCR_GEMINI = "ocr_gemini"
    const val PROVIDER_OCR_GOOGLE_VISION = "ocr_google_vision"
    const val PROVIDER_OCR_AZURE_VISION = "ocr_azure_vision"
    const val PROVIDER_OCR_CUSTOM_VISION = "ocr_custom_vision"

    const val PROVIDER_TRANS_GEMINI = "trans_gemini"
    const val PROVIDER_TRANS_GROQ = "trans_groq"
    const val PROVIDER_TRANS_DEEPL = "trans_deepl"
    const val PROVIDER_TRANS_AZURE = "trans_azure"
    const val PROVIDER_TRANS_DEEPSEEK = "trans_deepseek"
    const val PROVIDER_TRANS_LIBRE = "trans_libretranslate"
    const val PROVIDER_TRANS_CUSTOM_OPENAI = "trans_custom_openai"
    const val PROVIDER_TRANS_MYMEMORY = "trans_mymemory"

    val all: List<ApiProviderGuide> = listOf(
        ApiProviderGuide(
            providerId = PROVIDER_OCR_SPACE,
            title = "OCR.Space API",
            kind = ApiProviderKind.OCR,
            portalUrl = "https://ocr.space/ocrapi/freekey",
            freeTierSummary = "Tier gratuito até 25.000 requisições/mês (máx. 500/dia e limite de 1 MB por imagem).",
            privacyAndCostNote = "Envia a imagem da página para os servidores OCR.Space. Não exige cartão no plano gratuito.",
            supportsModelSelection = true,
            defaultModel = "2",
            tutorialSteps = listOf(
                "Acesse ocr.space/ocrapi/freekey no navegador e solicite sua Free API Key gratuita por e-mail.",
                "Copie a chave recebida na caixa de entrada (começa com 'K...').",
                "Cole a chave no campo OCR.Space do Project Nox e selecione Engine 2 (recomendado para mangás ocidentais) ou Engine 1.",
                "Use 'Testar conexão' no Gerenciador de Chaves para validar antes de traduzir um capítulo.",
            ),
            troubleshootingTips = listOf(
                "Erro E101/403: verifique se a chave não tem espaços extras ou se atingiu o teto diário gratuito.",
                "Páginas longas (>1 MB): o Project Nox comprime automaticamente para JPEG dentro do limite antes do envio.",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_OCR_GEMINI,
            title = "Gemini Vision OCR",
            kind = ApiProviderKind.OCR,
            portalUrl = "https://aistudio.google.com/apikey",
            freeTierSummary = "Google AI Studio oferece cota gratuita com limite de RPM/RPD ou faturamento por uso.",
            privacyAndCostNote = "Páginas são enviadas à API Google Gemini para transcrição multimodal.",
            supportsModelSelection = true,
            defaultModel = "gemini-2.5-flash",
            tutorialSteps = listOf(
                "Entre em aistudio.google.com/apikey com sua conta Google.",
                "Clique em 'Create API key' e selecione ou crie um projeto.",
                "Copie a chave 'AIza...' e cole no campo de Gemini Vision OCR ou crie um perfil nomeado.",
                "Deixe o modelo em gemini-2.5-flash para menor latência e menor consumo de cota.",
            ),
            troubleshootingTips = listOf(
                "HTTP 429: cota gratuita por minuto esgotada — aguarde 60s ou cadastre uma chave fallback no Gerenciador.",
                "HTTP 400/403: confira se a Generative Language API está ativa no projeto.",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_OCR_GOOGLE_VISION,
            title = "Google Cloud Vision OCR",
            kind = ApiProviderKind.OCR,
            portalUrl = "https://console.cloud.google.com/apis/library/vision.googleapis.com",
            freeTierSummary = "1.000 unidades gratuitas/mês; requer conta GCP com faturamento vinculado.",
            privacyAndCostNote = "Serviço corporativo pago após a franquia gratuita de 1.000 páginas/mês.",
            tutorialSteps = listOf(
                "No Google Cloud Console, crie ou selecione um projeto com faturamento ativo.",
                "Ative a API 'Cloud Vision API' no catálogo de APIs.",
                "Em Credenciais -> Criar credenciais -> Chave de API, gere sua chave e restrinja à Cloud Vision API.",
                "Cole a chave no Project Nox e teste a conexão.",
            ),
            troubleshootingTips = listOf(
                "HTTP 403 Billing Disabled: o Google Cloud Vision exige conta de faturamento mesmo dentro das 1.000 unidades grátis.",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_OCR_AZURE_VISION,
            title = "Azure AI Vision Read",
            kind = ApiProviderKind.OCR,
            portalUrl = "https://portal.azure.com/#create/Microsoft.CognitiveServicesComputerVision",
            freeTierSummary = "Tier F0 gratuito (20 chamadas/minuto e 5.000/mês) mediante conta Microsoft Azure.",
            privacyAndCostNote = "Envia páginas ao recurso Azure configurado pelo usuário (região à sua escolha).",
            requiresEndpoint = true,
            defaultEndpoint = "https://SEU-RECURSO.cognitiveservices.azure.com",
            tutorialSteps = listOf(
                "Acesse o Portal Azure e crie um recurso 'Computer Vision' (plano F0 gratuito ou S1).",
                "No menu 'Chaves e Ponto de Extremidade', copie KEY 1 e o Endpoint HTTPS.",
                "Cole ambos nos campos do Azure AI Vision no Project Nox.",
            ),
            troubleshootingTips = listOf(
                "HTTP 401/404: confirme que o Endpoint não inclui barra/caminho extra além da raiz cognitiveservices.azure.com.",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_OCR_CUSTOM_VISION,
            title = "API Customizada / Vision Local",
            kind = ApiProviderKind.OCR,
            portalUrl = "https://platform.openai.com/docs/guides/vision",
            freeTierSummary = "Gratuito em servidores locais (Ollama/vLLM/LM Studio) ou pago conforme provedor.",
            privacyAndCostNote = "Se apontado para sua rede local (LAN), nenhuma imagem sai da sua casa.",
            requiresApiKey = false,
            requiresEndpoint = true,
            supportsModelSelection = true,
            defaultEndpoint = "https://api.openai.com/v1/chat/completions",
            defaultModel = "gpt-4o-mini",
            tutorialSteps = listOf(
                "Suba um servidor compatível OpenAI Vision (ex: Ollama com Qwen2.5-VL ou OpenRouter/OpenAI).",
                "Informe a URL completa do endpoint '/v1/chat/completions' e o nome exato do modelo.",
                "Deixe a API Key vazia se o seu servidor na rede local não exigir autenticação Bearer.",
            ),
            troubleshootingTips = listOf(
                "Para acessar servidor no PC via emulador Android use http://10.0.2.2:11434/v1/chat/completions.",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_TRANS_GEMINI,
            title = "Google Gemini (Tradução)",
            kind = ApiProviderKind.TRANSLATOR,
            portalUrl = "https://aistudio.google.com/apikey",
            freeTierSummary = "Cota gratuita limitada por minuto/dia no Google AI Studio ou plano pago.",
            privacyAndCostNote = "Envia apenas texto OCR + contexto de página (ou chunk da novel) ao Gemini.",
            supportsModelSelection = true,
            defaultModel = "gemini-3.8-flash",
            tutorialSteps = listOf(
                "Abra aistudio.google.com/apikey e gere uma chave de API gratuita.",
                "Cole no Project Nox; para evitar esgotamento de cota em capítulos longos, você pode adicionar chaves extras como fallback.",
            ),
            troubleshootingTips = listOf(
                "Nunca cole chaves Groq ('gsk_...') no campo do Gemini.",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_TRANS_GROQ,
            title = "Groq Cloud (Tradução)",
            kind = ApiProviderKind.TRANSLATOR,
            portalUrl = "https://console.groq.com/keys",
            freeTierSummary = "Plano Developer gratuito com alta velocidade e limites de tokens/dia.",
            privacyAndCostNote = "Envia texto OCR/novel para inferência em nuvem Groq.",
            supportsModelSelection = true,
            defaultModel = "qwen/qwen3.8-27b",
            tutorialSteps = listOf(
                "Crie conta gratuita em console.groq.com/keys.",
                "Clique em 'Create API Key', copie o token 'gsk_...' e cole no Project Nox.",
                "Escolha um modelo recomendado no seletor de modelos do Groq.",
            ),
            troubleshootingTips = listOf(
                "HTTP 402/429: adicione uma segunda chave fallback ou configure Google Tradutor como fallback seguro.",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_TRANS_DEEPL,
            title = "DeepL API",
            kind = ApiProviderKind.TRANSLATOR,
            portalUrl = "https://www.deepl.com/pro-api",
            freeTierSummary = "DeepL API Free: 500.000 chars/mês (chave ':fx') ou pacote Developer Free de teste (até 1.000.000 chars); requer cadastro.",
            privacyAndCostNote = "O Project Nox detecta automaticamente o sufixo ':fx' para escolher api-free.deepl.com vs api.deepl.com.",
            tutorialSteps = listOf(
                "Crie conta DeepL API Free em deepl.com/pro-api (Developer Free / Free tier).",
                "Copie a Authentication Key (terminada em ':fx' no plano gratuito) em Account -> API Keys.",
                "Cole a chave no campo DeepL do Project Nox e execute 'Testar conexão'.",
            ),
            troubleshootingTips = listOf(
                "Erro 456: você atingiu a franquia de caracteres do plano Free (500k/mês ou teto da conta Developer).",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_TRANS_AZURE,
            title = "Azure AI Translator (F0 / Padrão)",
            kind = ApiProviderKind.TRANSLATOR,
            portalUrl = "https://portal.azure.com/#create/Microsoft.CognitiveServicesTextTranslation",
            freeTierSummary = "Camada F0 gratuita: 2.000.000 caracteres/mês — ideal para tradução automática de downloads.",
            privacyAndCostNote = "Envia texto ao endpoint global ou regional da Microsoft Azure Translator v3.0.",
            requiresEndpoint = false,
            requiresRegion = true,
            defaultRegion = "global",
            defaultEndpoint = "https://api.cognitive.microsofttranslator.com",
            tutorialSteps = listOf(
                "No Portal Azure, crie um recurso do tipo 'Translator' selecionando o nível F0 (Gratuito - 2M chars/mês).",
                "Em 'Keys and Endpoint', copie KEY 1 e a Região/Location (ex: brazilsouth, eastus ou global).",
                "Cole a chave e a região no Project Nox e clique em Testar conexão.",
            ),
            troubleshootingTips = listOf(
                "HTTP 401 com chave correta: quase sempre a Região está errada — para recursos globais use 'global', para regionais use o slug exato (ex: brazilsouth).",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_TRANS_DEEPSEEK,
            title = "DeepSeek API",
            kind = ApiProviderKind.TRANSLATOR,
            portalUrl = "https://platform.deepseek.com/api_keys",
            freeTierSummary = "API pré-paga de custo baixíssimo por milhão de tokens (sem plano gratuito recorrente).",
            privacyAndCostNote = "Textos enviados ao endpoint api.deepseek.com para modelos DeepSeek-V3/Chat.",
            supportsModelSelection = true,
            defaultModel = "deepseek-chat",
            defaultEndpoint = "https://api.deepseek.com/v1/chat/completions",
            tutorialSteps = listOf(
                "Acesse platform.deepseek.com/api_keys e gere uma chave API ('sk-...').",
                "Adicione saldo mínimo se sua conta for nova.",
                "Cole a chave no Project Nox mantendo o modelo 'deepseek-chat'.",
            ),
            troubleshootingTips = listOf(
                "HTTP 402 Insufficient Balance: carregue créditos na carteira da DeepSeek Platform.",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_TRANS_LIBRE,
            title = "LibreTranslate (Open Source)",
            kind = ApiProviderKind.TRANSLATOR,
            portalUrl = "https://libretranslate.com/",
            freeTierSummary = "100% gratuito e ilimitado se auto-hospedado (Docker/PC); instâncias públicas costumam cobrar chave.",
            privacyAndCostNote = "Com instância própria em LAN, nenhuma palavra sai da sua rede.",
            requiresApiKey = false,
            requiresEndpoint = true,
            defaultEndpoint = "https://libretranslate.com/translate",
            tutorialSteps = listOf(
                "Rode 'docker run -ti --rm -p 5000:5000 libretranslate/libretranslate' no seu PC, ou obtenha acesso em libretranslate.com.",
                "Aponte a URL para http://SEU-IP:5000/translate (ou http://10.0.2.2:5000/translate no emulador).",
                "Informe a API Key somente se o servidor exigir autenticação.",
            ),
            troubleshootingTips = listOf(
                "Se receber HTTP 400 API key required na URL pública oficial, use seu próprio servidor ou cadastre a chave.",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_TRANS_CUSTOM_OPENAI,
            title = "API Customizada (OpenAI / Ollama / OpenRouter)",
            kind = ApiProviderKind.TRANSLATOR,
            portalUrl = "https://openrouter.ai/keys",
            freeTierSummary = "Gratuito em modelos locais (Ollama / LM Studio) ou conforme créditos do provedor escolhido.",
            privacyAndCostNote = "Suporta qualquer gateway compatível com o formato OpenAI Chat Completions.",
            requiresApiKey = false,
            requiresEndpoint = true,
            supportsModelSelection = true,
            defaultEndpoint = "https://api.openai.com/v1/chat/completions",
            defaultModel = "gpt-4o-mini",
            tutorialSteps = listOf(
                "Informe a URL completa de chat completions (ex: https://openrouter.ai/api/v1/chat/completions ou http://192.168.1.10:11434/v1/chat/completions).",
                "Informe o ID exato do modelo disponível no provedor.",
                "Adicione a chave API se for um endpoint externo autenticado.",
            ),
            troubleshootingTips = listOf(
                "Sempre inclua '/chat/completions' ou '/v1/chat/completions' completo na URL.",
            ),
        ),
        ApiProviderGuide(
            providerId = PROVIDER_TRANS_MYMEMORY,
            title = "MyMemory (Online Gratuito sem Chave)",
            kind = ApiProviderKind.TRANSLATOR,
            portalUrl = "https://mymemory.translated.net/doc/spec.php",
            freeTierSummary = "5.000 caracteres/dia anônimo ou 50.000 caracteres/dia gratuitamente apenas informando um e-mail válido.",
            privacyAndCostNote = "Envia apenas o texto reconhecido para api.mymemory.translated.net.",
            requiresApiKey = false,
            tutorialSteps = listOf(
                "Pronto para usar sem chave ou cadastro.",
                "Opcionalmente, informe um e-mail de contato válido no campo abaixo para ampliar a cota diária gratuita de 5 mil para 50 mil caracteres/dia.",
            ),
            troubleshootingTips = listOf(
                "Ao atingir a cota diária gratuita, aguarde até a renovação ou alterne para Google Translate / ML Kit Offline.",
            ),
        ),
    )

    fun get(providerId: String): ApiProviderGuide? = all.firstOrNull { it.providerId == providerId }
}
