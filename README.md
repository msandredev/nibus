# Nibus

**Seu ônibus, ao vivo.** App Android de transporte público em tempo real, feito para dizer **que horas você precisa sair de casa** — e **qual ônibus pega perto de você** para chegar ao seu destino.

Começou em **São José dos Pinhais (PR)** e agora também atende **Curitiba**, inclusive viagens entre as duas cidades pelas linhas metropolitanas **E21, E11, E12 e E32**. Você não precisa escolher cidade: digite um endereço, terminal ou bairro e o app descobre sozinho onde buscar as linhas.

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

- **Destino primeiro**: digite um endereço, terminal, rua ou bairro. O app encontra as paradas próximas e mostra as linhas que passam perto de você e vão até lá.
- **Sem escolher cidade**: a cidade é detectada pelo endereço e pela sua localização.
- **Linhas diretas, com uma baldeação e com duas baldeações**, ordenadas pelo horário de chegada.
- **Viagens entre São José dos Pinhais e Curitiba**: o app combina a linha local até o terminal, uma linha metropolitana (**E21, E11, E12 ou E32**) e a linha de Curitiba até o destino — com até duas baldeações.
- **Abertura mais rápida**: o índice de paradas das duas cidades é carregado em segundo plano ao abrir o app.
- **Permissões uma única vez**: localização e notificações são pedidas juntas na primeira abertura.
- **Hora de sair** calculada com caminhada até o ponto + folga de segurança.
- **Localização em tempo real**: recalcula a caminhada enquanto você se move e ordena as paradas mais próximas.
- **Busca com sugestões**: ao digitar na Início, o app já sugere endereços, números e lugares comerciais/públicos (shopping, terminal, hospital etc.) para você escolher direto.
- **Histórico de buscas**: as últimas viagens ficam salvas; toque em uma para repetir origem, destino e abrir as opções novamente.
- **Origem e destino editáveis**: escolha a origem (localização atual ou endereço/lugar) e o destino; é possível inverter os dois.
- **Horários de viagem**: planeje com **Agora**, **Partir às** ou **Chegar até**, incluindo o dia seguinte quando necessário.
- **Rotas e Acompanhar**: a sheet de rotas fica compacta; a linha do tempo só aparece no modo **Acompanhar**, deixando o mapa grande.
- **Mapa limpo**: no modo Rotas aparece só a rota escolhida, com caminhadas tracejadas; os outros veículos ficam no mapa de Linhas/Acompanhar.
- **Mapa ao vivo na tela inicial**: mapa grande com todos os veículos da cidade, com filtro por linha e botão de expandir. O mapa fica parado; os veículos se movem.
- **Toque em um ônibus**: veja a linha, o trajeto, o sentido e os próximos horários no ponto para decidir se pega agora ou espera outro.
- **Opções de rota no mapa**: depois de escolher o endereço, o mapa ocupa quase a tela inteira e desenha cada linha da rota na sua cor. A opção escolhida fica destacada e as outras aparecem mais suaves para comparar. As linhas urbanas de Curitiba usam o traçado oficial do GTFS (`shapes.txt`), e as metropolitanas usam o traçado da rede Metrocard; ao trocar de rota, o mapa anima o zoom para caber o percurso na tela.
- **Paradas e baldeações**: o botão **Paradas** abre um itinerário animado com todas as paradas entre embarque e desembarque de cada linha, além das baldeações a pé, com tempo e distância.
- **Linha do tempo da rota**: deslize a barra (ou toque em play) para ver o ônibus percorrendo o traçado; o mapa acompanha o veículo suavemente e mostra o nome da parada em que ele está passando.
- **Ônibus atual na linha do tempo**: o pino muda de linha nas baldeações e mostra o número e o nome da linha (ex.: 500 · LIGEIRÃO BOQUEIRÃO) conforme o trecho.
- **Principais paradas no cartão**: embarque, baldeações e desembarque aparecem em uma lista curta no próprio cartão, com o número da linha e opção de pular para aquele ponto.
- **Trechos a pé tracejados**: a caminhada da sua localização até o primeiro ponto, entre as baldeações e do desembarque até o destino é desenhada com linha pontilhada no mapa, seguindo as ruas.
- **Trecho do ônibus destacado**: antes do embarque e depois do desembarque, a linha da ônibus aparece mais suave; só o trecho que você realmente vai percorrer fica forte.
- **Desembarque mais próximo**: o planejador escolhe a parada de desembarque mais próxima do endereço e mostra o tempo/distância da caminhada final.
- **Localização sem travar o plano**: se o GPS ainda não entregou uma posição, o app usa a última localização conhecida (ou a origem da última busca) e continua planejando. O pedido de permissão não reaparece depois de concedido.
- **Rotas estáveis**: a atualização periódica da localização não limpa mais as opções nem volta a seleção para a Rota 1; o mapa e o cartão ficam onde você deixou.
- **Caminhada final curta**: quando a melhor rota deixaria mais de 500 m a pé, o app procura uma conexão extra de ônibus e coloca essa alternativa no topo, mostrando o tempo/distância final menor.
- **Número no endereço**: a busca aceita rua + número (ex.: “Rua Willibaldo Kayser, 308”) e mostra a rua com o número no resultado.
- **Principais pontos na linha do tempo**: chips de embarque, baldeação e desembarque mostram os nomes dos pontos principais; toque em um deles para pular direto para aquela parte da rota.
- **Endereço exato**: a busca aceita rua, número, bairro ou terminal e lista os endereços encontrados para você escolher o ponto certo — não só paradas de ônibus.
- **Linhas perto do destino**: quando não há uma rota completa no momento, o app mostra as linhas que passam perto do endereço, com a caminhada até cada ponto.
- **Opções de caminhada**: cada rota mostra os minutos e a distância em metros até o ponto, com alternativas em ruas próximas. Nas baldeações sem integração, o app mostra quanto você precisa andar até o outro ponto.
- **Cor oficial da linha** nos badges, no mapa e nas opções — e **prefixo do veículo** quando disponível.
- **Mapa ao vivo** com todos os veículos, traçado da linha, paradas e sua localização. Filtre por linha e toque em um ônibus para ver rota e horários.
- **Widget na tela inicial** com o próximo ônibus e a hora de sair.
- **Avisos automáticos** na hora de sair para o próximo ônibus que você consegue pegar.
- **Alarme local** pontual, mesmo com o app fechado.
- **Sem conta, sem anúncios e sem servidor próprio**.

## Cidades e tempo real

| Cidade | Fonte | Tempo real |
| --- | --- | --- |
| São José dos Pinhais (PR) | Bus2/Mobilibus | ✅ Sim |
| Curitiba (PR) | GTFS oficial da URBS | ⚠️ Opcional com código URBS |
| SJP ↔ Curitiba | Linhas metropolitanas E21/E11/E12/E32 (AMEP) | ⚠️ Horário programado |

### Curitiba: o que existe de tempo real

Pesquisei as alternativas disponíveis:

- A **URBS** oferece posições dos veículos por um web service (`transporteservico.urbs.curitiba.pr.gov.br/getVeiculos.php`) que exige **login e código de acesso pessoais**, concedidos por solicitação via **Lei de Acesso à Informação**. As posições são atualizadas pelos ônibus a cada ~2 minutos.
- **Não existe uma API pública sem autenticação** para Curitiba. Cittamobi, Moovit e Busão Curitiba exibem tempo real por acordos/credenciais próprias; não é apropriado raspar esses serviços.
- O projeto open-source [`LucasStop/curitiba-bus-app`](https://github.com/LucasStop/curitiba-bus-app) usa um backend Supabase com o código da URBS como segredo — não é uma fonte pública reutilizável.

Por isso o Nibus:

1. Usa o **GTFS público da URBS** para linhas, paradas e horários programados.
2. Permite, **opcionalmente**, colar um **código URBS pessoal** em *Ajustes → Curitiba · Tempo real* para mostrar os veículos no mapa, respeitando o limite de uma consulta a cada 2 minutos.
3. Não faz scraping de Cittamobi/Moovit e não inclui código de terceiros.

Para ir de uma cidade à outra, o Nibus usa as linhas metropolitanas que ligam São José dos Pinhais a Curitiba:

- **E21** — Terminal Central (SJP) ↔ Terminal Boqueirão;
- **E11** — Terminal Afonso Pena (SJP) ↔ Terminal Boqueirão;
- **E32** — Aeroporto Afonso Pena (SJP) ↔ Terminal Boqueirão;
- **E12** — Terminal Afonso Pena (SJP) ↔ Terminal Centenário.

Os horários são programados e não têm tempo real.

## Baixar e instalar

1. Abra a página de **[Releases](https://github.com/msandredev/nibus/releases/latest)**.
2. Baixe o `Nibus-*.apk`.
3. No Android, permita a instalação de apps de fontes desconhecidas.
4. Instale e abra o Nibus.

Requisitos: Android 8.0 (API 26) ou superior.

## Como usar

1. Digite o destino na busca da **Início** ou abra o fluxo de destino.
2. Ajuste a **Origem** (padrão: minha localização) e digite uma rua, número, bairro, terminal ou lugar. O app sugere endereços e pontos de interesse; escolha o local exato.
3. Escolha **Agora**, **Partir às** ou **Chegar até** para planejar o horário.
4. O app detecta a cidade e abre o mapa com as opções de rota desenhadas. Use os botões **Rota 1, Rota 2…** para comparar.
5. Toque em **Iniciar** para abrir o modo **Acompanhar**, com a linha do tempo fina; deslize ou use play para percorrer a rota.
6. Use **“Veículos”** para ver os veículos daquela linha em tempo real, ou toque na opção para acompanhar a primeira linha. Se o destino estiver na outra cidade, a opção inclui uma linha metropolitana (**E21, E11, E12 ou E32**).
7. No mapa de Linhas, toque em uma linha para mostrar somente os veículos dela. Toque em um ônibus para ver o trajeto e os próximos horários no ponto.
8. Localização e notificações são pedidas na primeira abertura. Em **Ajustes**, configure a folga, os avisos automáticos e o widget.

### “Para onde?”

O Nibus combina:

- geocodificação do endereço via **OpenStreetMap/Nominatim**;
- um índice local de paradas de São José dos Pinhais e Curitiba;
- geocodificação de ruas e endereços, com lista para escolher o local exato;
- paradas num raio de até 2 km da sua localização, com **minutos e metros de caminhada**;
- várias opções de primeira linha, inclusive em ruas próximas;
- linhas que passam no ponto **antes** do destino no mesmo sentido;
- até **duas baldeações**; em viagens entre cidades, uma delas é uma linha metropolitana;
- baldeações a pé de até 600 m quando não há integração entre os pontos.

O índice é montado na primeira utilização e carregado em segundo plano nas aberturas seguintes. Em Curitiba, o GTFS (~9 MB, com `shapes.txt`) é baixado uma vez e renovado a cada 30 dias. No mapa de rotas, as linhas urbanas usam o traçado oficial da linha e as metropolitanas usam o traçado publicado no projeto Metrocard do Bus2 (E21/E11/E12/E32). Para os veículos ao vivo de uma linha específica, use **“Ver veículos”**.

Na primeira abertura depois de atualizar para a 0.10, o GTFS de Curitiba é reimportado uma vez para incluir os traçados (`shapes.txt`) e o índice é reconstruído. Isso pode levar alguns segundos; depois fica salvo no aparelho. Os traçados das linhas metropolitanas são buscados online na primeira vez que você planeja uma viagem entre cidades.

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

Build de release assinado:

```bash
cp keystore.properties.example keystore.properties
# edite com o caminho da sua keystore e as senhas
./gradlew :app:assembleRelease
```

## Fonte dos dados

**São José dos Pinhais:** endpoints públicos usados pelo site [bus2.mobilibus.com.br](https://bus2.mobilibus.com.br/pr/sao-jose-dos-pinhais), a plataforma por trás do app oficial VEM (projeto 898). Não é uma API oficial documentada e pode mudar sem aviso.

**Curitiba:** GTFS público da URBS em `files.urbs.curitiba.pr.gov.br/google/google_transit.zip`. O tempo real de veículos é opcional e usa o código pessoal do usuário.

**Conexão entre cidades:** linhas metropolitanas E21, E11 e E32, com horários publicados pela Viação São José em `viacaosaojose.com.br/horarios-e-itinerarios`, e E12, com horário publicado pela AMEP em `amep.pr.gov.br/linhasehorarios`. Os traçados e a lista de paradas são obtidos do projeto Metrocard (Bus2, projeto 661). É uma rede que não possui GTFS público; os horários podem mudar sem aviso.

**Endereços:** busca via Nominatim/OpenStreetMap, limitada à região de Curitiba, com cache e limite de uma requisição por segundo. Nenhum endereço é enviado sem você iniciar a busca.

O mapa usa o basemap escuro **Esri Dark Gray Canvas** (com atribuição) e não exige chave de API. Para redes com DNS quebrado (por exemplo, VPN com DNS próprio), o app resolve os hosts públicos por **DNS-over-HTTPS** como fallback.

Os veículos de São José dos Pinhais vêm do feed Bus2/Mobilibus do projeto 898. Em Curitiba, o mapa em tempo real depende do **código pessoal da URBS** configurado em Ajustes. Ao filtrar por uma linha, o app mostra somente os veículos dela e o traçado da rota; ao tocar em um veículo, mostra a linha, o sentido e os próximos horários no ponto mais próximo.

Projeto pessoal e independente, sem vínculo com a prefeitura, Viação São José, URBS ou Mobilibus.

## Estrutura

```
app/src/main/java/br/dev/nibus/
├── data/          # APIs, GTFS, geocodificação, modelos, índice e persistência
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

- Curitiba usa horários programados; o mapa em tempo real só funciona com um código URBS pessoal.
- O mapa mostra os veículos da cidade atual. As linhas metropolitanas podem aparecer no mapa quando o feed do Bus2 as inclui, mas o planejamento de chegada delas usa os horários programados.
- A busca cobre linhas diretas e no máximo **duas baldeações**; em viagens entre cidades, uma delas é uma linha metropolitana.
- Os horários das linhas metropolitanas são os publicados pela Viação São José e pela AMEP, sem tempo real. A E21 não tem serviço aos domingos na tabela da operadora. Podem mudar sem aviso.
- Os traçados das linhas metropolitanas vêm do projeto Metrocard do Bus2; se o serviço não responder, a linha de ligação pode aparecer como reta entre os terminais.
- A geocodificação usa Nominatim; endereços muito novos ou rurais podem não ser encontrados.
- O índice de paradas é montado na primeira utilização e carregado em segundo plano nas aberturas seguintes.
- Avisos em segundo plano podem atrasar em aparelhos com economia de bateria agressiva.
- Em Android 12+, o alarme exato pode cair para um alarme inexato se a permissão não estiver disponível.

## Licença

© 2026 André Meira. Todos os direitos reservados. O repositório é público para consulta e download do app. Entre em contato antes de reutilizar o código ou publicar versões derivadas.

Fontes e bibliotecas de terceiros mantêm suas próprias licenças: Bebas Neue (OFL), osmdroid (Apache 2.0), OkHttp (Apache 2.0), WorkManager (Apache 2.0), Esri/OpenStreetMap, Nominatim e URBS/GTFS (termos dos provedores).
