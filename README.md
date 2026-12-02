# Nibus

**Seu ônibus, ao vivo.** App Android de transporte público em tempo real, feito para dizer **que horas você precisa sair de casa** — e **qual ônibus pega perto de você** para chegar ao seu destino.

Começou em **São José dos Pinhais (PR)** e foi estruturado para crescer para Curitiba e outras cidades.

[![Download APK](https://img.shields.io/badge/Download-APK-B8FF3C?style=for-the-badge&logo=android&logoColor=07110B)](https://github.com/msandredev/nibus/releases/latest)

![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white) ![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-B8FF3C) ![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)

## Screenshots

| Início | Para onde? |
| --- | --- |
| ![Início](docs/screenshots/home.png) | ![Para onde](docs/screenshots/plan.png) |

| Mapa ao vivo | Ajustes |
| --- | --- |
| ![Mapa](docs/screenshots/map.png) | ![Ajustes](docs/screenshots/settings.png) |

## Funcionalidades

- **Próximo ônibus que dá tempo de pegar**, com contagem regressiva.
- Se o próximo já não for possível, o app avisa e mostra o seguinte.
- **Hora de sair** calculada com caminhada até o ponto + folga de segurança.
- **“Para onde?”**: informe o destino e veja as linhas que passam perto de você e vão até lá.
- **Localização em tempo real**: recalcula a caminhada enquanto você se move e ordena as paradas mais próximas.
- **Mapa ao vivo** com veículos, traçado da linha, paradas e sua localização.
- **Widget na tela inicial** com o próximo ônibus e a hora de sair.
- **Avisos automáticos** na hora de sair para o próximo ônibus que você consegue pegar.
- **Alarme local** pontual, mesmo com o app fechado.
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

1. Toque em **“Escolher linha e parada”** para configurar seu trajeto fixo, ou use a aba **Destino** para descobrir uma linha.
2. Em **Ajustes**, permita a localização e informe sua folga de segurança.
3. Ative os **avisos automáticos** ou toque em **“avisar”** para um alarme pontual.
4. Adicione o **widget** pela tela inicial (Ajustes → Widget).

### “Para onde?”

Digite o nome de um terminal, rua ou bairro. O Nibus monta um índice local das paradas de todas as linhas na primeira vez (fica salvo no aparelho) e cruza:

- paradas num raio de até 2 km da sua localização;
- linhas que passam nessa parada **antes** do destino no mesmo sentido;
- previsão de chegada no ponto e tempo aproximado de viagem.

O resultado mostra as linhas diretas ordenadas pelo horário de saída. Ainda não há suporte a baldeação.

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
├── data/          # API, envelope AES, modelos, índice de paradas e persistência
├── notify/        # notificações, alarme manual, avisos automáticos e boot
├── ui/            # telas Compose, tema e mapa osmdroid
├── util/          # localização em tempo real e cálculo de caminhada
├── widget/        # widget da tela inicial
├── work/          # atualização periódica e agendamento em background
├── App.kt         # navegação
├── MainActivity.kt
├── MainViewModel.kt
└── PlanViewModel.kt
```

## Limitações conhecidas

- As previsões dependem da disponibilidade do serviço Bus2/Mobilibus.
- O alarme é agendado com a previsão do momento; se o ônibus atrasar, reabra o app para recalcular.
- Em Android 12+, o alarme exato pode cair para um alarme inexato se a permissão não estiver disponível.
- O Android pode atrasar avisos em segundo plano (principalmente em fabricantes com economia de bateria agressiva).
- A busca de destino cobre apenas linhas diretas, sem baldeação.
- O índice de paradas é montado na primeira execução e fica salvo por até 30 dias.

## Licença

© 2026 André Meira. Todos os direitos reservados. O repositório é público para consulta e download do app. Entre em contato antes de reutilizar o código ou publicar versões derivadas.

Fontes e bibliotecas de terceiros mantêm suas próprias licenças: Bebas Neue (OFL), osmdroid (Apache 2.0), OkHttp (Apache 2.0), WorkManager (Apache 2.0), Esri/OpenStreetMap (termos dos provedores).
