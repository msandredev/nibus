# Nibus

**Seu ônibus, ao vivo.** App Android de transporte público em tempo real, feito para dizer **que horas você precisa sair de casa** — e **qual ônibus pega perto de você** para chegar ao seu destino.

Começou em **São José dos Pinhais (PR)** e agora também atende **Curitiba**.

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
- **Rotas com uma baldeação** quando não há linha direta.
- **Localização em tempo real**: recalcula a caminhada enquanto você se move e ordena as paradas mais próximas.
- **Cor oficial da linha** nos badges, no mapa e nas opções — e **prefixo do veículo** quando disponível.
- **Mapa ao vivo** com veículos, traçado da linha, paradas e sua localização.
- **Widget na tela inicial** com o próximo ônibus e a hora de sair.
- **Avisos automáticos** na hora de sair para o próximo ônibus que você consegue pegar.
- **Alarme local** pontual, mesmo com o app fechado.
- **Duas cidades**: São José dos Pinhais e Curitiba.
- **Sem conta, sem anúncios e sem servidor próprio**.

## Cidades atendidas

| Cidade | Fonte | Situação |
| --- | --- | --- |
| São José dos Pinhais (PR) | Bus2/Mobilibus | ✅ Tempo real |
| Curitiba (PR) | GTFS oficial da URBS | ✅ Horários programados |
| Outras cidades | — | 🔜 Planejado |

### Por que Curitiba ainda não tem tempo real?

A URBS fornece posições dos veículos por um web service que exige **login e código de acesso pessoais**, concedidos mediante solicitação (Lei de Acesso à Informação). Sem essa credencial, o Nibus usa o **GTFS público oficial** (`files.urbs.curitiba.pr.gov.br/google/google_transit.zip`) para paradas, linhas e horários.

O app já está estruturado para receber um provedor de tempo real da URBS quando houver uma credencial autorizada.

## Baixar e instalar

1. Abra a página de **[Releases](https://github.com/msandredev/nibus/releases/latest)**.
2. Baixe o `Nibus-*.apk`.
3. No Android, permita a instalação de apps de fontes desconhecidas para o navegador/gerenciador de arquivos.
4. Instale e abra o Nibus.

Requisitos: Android 8.0 (API 26) ou superior.

## Como usar

1. Em **Ajustes → Cidade**, escolha São José dos Pinhais ou Curitiba.
2. Toque em **“Escolher linha e parada”** para configurar seu trajeto fixo, ou use a aba **Destino** para descobrir uma linha.
3. Permita a localização e informe sua folga de segurança.
4. Ative os **avisos automáticos** ou toque em **“avisar”** para um alarme pontual.
5. Adicione o **widget** pela tela inicial (Ajustes → Widget).

### “Para onde?”

Digite o nome de um terminal, rua ou bairro. O Nibus monta um índice local das paradas de todas as linhas na primeira vez (fica salvo no aparelho) e cruza:

- paradas num raio de até 2 km da sua localização;
- linhas que passam nessa parada **antes** do destino no mesmo sentido;
- **uma baldeação** com até 350 m de caminhada entre os pontos;
- previsão de chegada no ponto e tempo aproximado de viagem.

O resultado mostra as opções ordenadas pelo horário de chegada, com a cor de cada linha. Ainda não há suporte a duas ou mais baldeações.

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

**São José dos Pinhais:** o app consome os mesmos endpoints públicos usados pelo site [bus2.mobilibus.com.br](https://bus2.mobilibus.com.br/pr/sao-jose-dos-pinhais), a plataforma por trás do app oficial VEM (projeto 898). Eles não são uma API oficial documentada e podem mudar sem aviso.

**Curitiba:** o app baixa o GTFS público da URBS na primeira utilização (cerca de 9 MB), importa para um banco local e usa os horários programados. O feed é atualizado periodicamente e o app renova o cache a cada 30 dias.

O mapa usa o basemap escuro **Esri Dark Gray Canvas** (com atribuição) e não exige chave de API. Para redes com DNS quebrado (por exemplo, VPN com DNS próprio), o app resolve os hosts públicos por **DNS-over-HTTPS** como fallback.

Este é um projeto pessoal e independente, não afiliado à prefeitura, à Viação São José, à URBS ou à Mobilibus.

## Estrutura

```
app/src/main/java/br/dev/nibus/
├── data/          # API, GTFS, envelope AES, modelos, índice e persistência
├── notify/        # notificações, alarme manual, avisos automáticos e boot
├── ui/            # telas Compose, tema, cores das linhas e mapa osmdroid
├── util/          # localização em tempo real e cálculo de caminhada
├── widget/        # widget da tela inicial
├── work/          # atualização periódica e agendamento em background
├── App.kt         # navegação
├── MainActivity.kt
├── MainViewModel.kt
└── PlanViewModel.kt
```

## Limitações conhecidas

- Curitiba usa horários programados; não há posição dos veículos em tempo real sem credencial da URBS.
- O feed GTFS de Curitiba é importado na primeira utilização e pode ficar até 30 dias em cache.
- São José dos Pinhais depende da disponibilidade do serviço Bus2/Mobilibus.
- A busca de destino cobre linhas diretas e no máximo **uma baldeação**.
- O alarme é agendado com a previsão do momento; se o ônibus atrasar, reabra o app para recalcular.
- Em Android 12+, o alarme exato pode cair para um alarme inexato se a permissão não estiver disponível.
- O Android pode atrasar avisos em segundo plano (principalmente em fabricantes com economia de bateria agressiva).
- A busca por destino usa nomes de paradas/ruas do GTFS; não é um geocodificador de endereços livres.

## Licença

© 2026 André Meira. Todos os direitos reservados. O repositório é público para consulta e download do app. Entre em contato antes de reutilizar o código ou publicar versões derivadas.

Fontes e bibliotecas de terceiros mantêm suas próprias licenças: Bebas Neue (OFL), osmdroid (Apache 2.0), OkHttp (Apache 2.0), WorkManager (Apache 2.0), Esri/OpenStreetMap e URBS/GTFS (termos dos provedores).
