# Nibus

**Seu ônibus, ao vivo.** App Android de transporte público em tempo real, feito para dizer **que horas você precisa sair de casa** — não só quando o ônibus passa.

Começou em **São José dos Pinhais (PR)** e foi estruturado para crescer para Curitiba e outras cidades.

[![Download APK](https://img.shields.io/badge/Download-APK-B8FF3C?style=for-the-badge&logo=android&logoColor=07110B)](https://github.com/msandredev/nibus/releases/latest)

![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white) ![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-B8FF3C) ![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)

## Screenshots

| Início | Mapa ao vivo | Ajustes |
| --- | --- | --- |
| ![Início](docs/screenshots/home.png) | ![Mapa](docs/screenshots/map.png) | ![Ajustes](docs/screenshots/settings.png) |

## Funcionalidades

- **Próximo ônibus que dá tempo de pegar**, com contagem regressiva.
- Se o próximo já não for possível, o app avisa e mostra o seguinte.
- **Hora de sair** calculada com caminhada até o ponto + folga de segurança.
- **Mapa ao vivo** com veículos, traçado da linha, paradas e sua localização.
- **Alarme local** para avisar na hora de sair, mesmo com o app fechado.
- **Várias linhas favoritas**, busca por número/nome da linha e por rua/parada.
- **Sem conta, sem anúncios e sem servidor próprio**: o app fala direto com a fonte pública de dados.

## Cidades atendidas

| Cidade | Situação |
| --- | --- |
| São José dos Pinhais (PR) | ✅ Funcionando |
| Curitiba (PR) | 🔜 Planejado |
| Outras cidades | 🔜 Planejado |

A estrutura foi pensada para evoluir: cada cidade pode entrar como um novo provedor de dados. Curitiba usa outra fonte (URBS), então será um provedor separado.

## Baixar e instalar

1. Abra a página de **[Releases](https://github.com/msandredev/nibus/releases/latest)**.
2. Baixe o `Nibus-*.apk`.
3. No Android, permita a instalação de apps de fontes desconhecidas para o navegador/gerenciador de arquivos.
4. Instale e abra o Nibus.

Requisitos: Android 8.0 (API 26) ou superior.

## Como usar

1. Toque em **“Escolher linha e parada”**.
2. Selecione a linha → o sentido → a parada.
3. Em **Ajustes**, informe quanto tempo você leva a pé e a folga de segurança.
4. Toque em **“avisar”** para receber a notificação na hora de sair.

## Como compilar

Requisitos:

- JDK 17 ou 21
- Android SDK com `platforms;android-35` e `build-tools;35.0.0`

```bash
git clone https://github.com/msandredev/nibus.git
cd nibus
echo "sdk.dir=$HOME/android-sdk" > local.properties
./gradlew :app:assembleDebug
```

APK de debug:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Build de release assinado (keystore fora do repositório):

```bash
cp keystore.properties.example keystore.properties
# edite com o caminho da sua keystore e as senhas
./gradlew :app:assembleRelease
```

## Fonte dos dados

O transporte de São José dos Pinhais é atendido pela Auto Viação São José, BRT Curitiba/Sanjotur e linhas metropolitanas. As previsões e posições usadas pelo app oficial **VEM** vêm da plataforma **Bus2/Mobilibus** (projeto 898).

O app consome os mesmos endpoints públicos usados pelo site [bus2.mobilibus.com.br](https://bus2.mobilibus.com.br/pr/sao-jose-dos-pinhais). Eles não são uma API oficial documentada e podem mudar sem aviso. Este é um projeto pessoal e independente, não afiliado à prefeitura, à Viação São José, à URBS ou à Mobilibus.

O mapa usa o basemap escuro **Esri Dark Gray Canvas** (com atribuição) e não exige chave de API. Para redes com DNS quebrado (por exemplo, VPN com DNS próprio), o app resolve os hosts públicos por **DNS-over-HTTPS** como fallback.

## Estrutura

```
app/src/main/java/br/dev/nibus/
├── data/          # API, envelope AES, modelos, DNS resiliente e persistência
├── notify/        # canal de notificação e alarme de saída
├── ui/            # telas Compose, tema e mapa osmdroid
├── util/          # localização e cálculo de caminhada
├── App.kt         # navegação
├── MainActivity.kt
└── MainViewModel.kt
```

## Limitações conhecidas

- As previsões dependem da disponibilidade do serviço Bus2/Mobilibus.
- O alarme é agendado com a previsão do momento; se o ônibus atrasar, reabra o app para recalcular.
- Em Android 12+, o alarme exato pode cair para um alarme inexato se a permissão não estiver disponível.
- O app é focado no passageiro: não é um planejador de rotas completo.

## Licença

© 2026 André Meira. Todos os direitos reservados. O repositório é público para consulta e download do app. Entre em contato antes de reutilizar o código ou publicar versões derivadas.

Fontes e bibliotecas de terceiros mantêm suas próprias licenças: Bebas Neue (OFL), osmdroid (Apache 2.0), OkHttp (Apache 2.0), Esri/OpenStreetMap (termos dos provedores).
