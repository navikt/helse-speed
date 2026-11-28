# Speed

Mellomlager foran PDL. Appene i team SAS henter personopplysninger og identer fra Speed i stedet for å spørre PDL direkte.

## Apper

| App | Modul | Hva den gjør |
|---|---|---|
| speed-api | [api](api) | Svarer med personopplysninger og identer, fra mellomlageret eller fra PDL |
| speed-async | [async](async) | Tømmer mellomlageret når PDL melder om endringer på en person |

## Integrasjoner

### speed-api

- **Svarer** andre apper i team SAS med personopplysninger, identer, vergemål og fremtidsfullmakter og geografisk tilknytning. Blant brukerne er Spesialist, Spedisjon, Sporbar, Spanner, Spennende, Vedtaksfeed og flere sparkel- og spre-apper.
- **Henter** opplysningene fra PDL når de ikke ligger i mellomlageret.
- **Lagrer** svarene i et mellomlager i Valkey.

### speed-async

- **Mottar** endringer på personer fra PDL på topicen `pdl.leesah-v1`.
- **Ber** speed-api tømme mellomlageret for alle identene til personen.

## Kom i gang

For å komme kjapt i gang anbefales det å bruke `tbd-libs`.
Siste versjon finner du på [pakkeoversikten](https://github.com/navikt/tbd-libs/packages/2297521).

**build.gradle.kts**:
```kotlin
val tbdLibsVersion = "2026.01.22-09.16-1d3f6039"

dependencies {
    api("com.github.navikt.tbd-libs:azure-token-client-default:$tbdLibsVersion")
    api("com.github.navikt.tbd-libs:retry:$tbdLibsVersion")
    api("com.github.navikt.tbd-libs:speed-client:$tbdLibsVersion")
}
```

**applikasjonskode**:
```kotlin
val env = System.getenv()
val httpClient = HttpClient.newHttpClient()
val azure = createAzureTokenClientFromEnvironment(env)
val speedClient = SpeedClient(httpClient, jacksonObjectMapper().registerModule(JavaTimeModule()), azure)

// bruker retry-biblioteket for retries
val identer = retryBlocking {
    when (val svar = speedClient.hentFødselsnummerOgAktørId("identen man søker på", callId)) {
        is Result.Error -> throw RuntimeException(svar.error, svar.cause)
        is Result.Ok -> svar.value
    }
}
```

## API

| Endepunkt | Svarer med |
|---|---|
| `POST /api/person` | Navn, fødselsdato, dødsdato, kjønn og adressebeskyttelse |
| `POST /api/ident` | Gjeldende fødselsnummer, aktør-id og NPID |
| `DELETE /api/ident` | Tømmer mellomlageret for identene i forespørselen |
| `POST /api/alle_identer` | Alle identene til personen, både gjeldende og historiske |
| `POST /api/historiske_identer` | Tidligere fødselsnumre |
| `POST /api/vergemål_eller_fremtidsfullmakt` | Vergemål og fremtidsfullmakter |
| `POST /api/geografisk_tilknytning` | Kommune, bydel eller land personen hører til |

Svarene har feltet `kilde`, som er `CACHE` eller `PDL`. Under er noen av endepunktene beskrevet i detalj.

### Autentisering

Azure Bearer Token

### Call Id

Settes som `callId`-header. Viss det ikke er satt vil Speed lage en.

### Endepunkter

#### `POST /api/person` — opplysninger om en ident

##### Request Body
```json
{
  "ident": "[identen_man_søker_på. fnr/aktørId/npid]"
}
```

##### Response

###### HTTP 404 om identen ikke finnes
###### HTTP 500 ved feil
**Response body**:
```json
{
  "feilmelding": "en feilmelding som kan forklare problemet",
  "callId": "callId fra requesten"
}
```
###### HTTP 200 ved OK
**Response body**:
```json
{
  "fødselsdato": "1992-08-02",
  "dødsdato": null,
  "fornavn": "NORMAL",
  "mellomnavn": null,
  "etternavn": "MUFFINS",
  "adressebeskyttelse": "UGRADERT",
  "kjønn": "MANN",
  "kilde": "CACHE"
}
```

---------

#### `POST /api/ident` — gjeldende identer

##### Request Body
```json
{
  "ident": "[identen_man_søker_på. fnr/aktørId/npid]"
}
```

##### Response

###### HTTP 404 om identen ikke finnes
###### HTTP 500 ved feil
**Response body**:
```json
{
  "feilmelding": "en feilmelding som kan forklare problemet",
  "callId": "callId fra requesten"
}
```
###### HTTP 200 ved OK
**Response body**:
```json
{
  "fødselsnummer": "02889298149",
  "aktørId": "2236655458597",
  "npid": null,
  "kilde": "CACHE"
}
```

---------

#### `POST /api/historiske_identer` — historiske identer

##### Request Body
```json
{
  "ident": "[identen_man_søker_på. fnr/aktørId/npid]"
}
```

##### Response

###### HTTP 404 om identen ikke finnes
###### HTTP 500 ved feil
**Response body**:
```json
{
  "feilmelding": "en feilmelding som kan forklare problemet",
  "callId": "callId fra requesten"
}
```
###### HTTP 200 ved OK
**Response body**:
```json
{
  "fødselsnumre": ["gammelt_fnr", "enda_eldre_fnr"],
  "kilde": "CACHE"
}
```

# Henvendelser
Spørsmål knyttet til koden eller prosjektet kan stilles som issues her på GitHub.

## For NAV-ansatte
Interne henvendelser kan sendes via Slack i kanalen #sykepenger-værsågod.
