package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Deltakelsen slik Team Valp får den på [DELTAKELSER_TOPIC]. Kontrakten er beskrevet i
 * `tiltakshistorikk/README.md`. Feltnavnene følger `TiltakAvtaleHendelseDto` fra Team Tiltak der de
 * betyr det samme.
 *
 * Har fødselsnummeret til deltakeren og skal ikke logges. [toString] utelater det.
 */
@OptIn(ExperimentalTime::class)
@Serializable
data class EkspertbistandDeltakelseMelding(
    /** Sak-ID, også Kafka-nøkkel. */
    val deltakelseId: String,
    val deltakerFnr: String,
    val virksomhetsnummer: String,
    val startDato: LocalDate,
    /** Inklusiv. */
    val sluttDato: LocalDate,
    val status: Status,
    /** Tidspunktet vedtaket ble fattet. */
    val opprettetTidspunkt: Instant,
    /** Når statusen sist ble endret hos oss. Øker for hver melding på samme deltakelse. */
    val sistEndret: Instant,
) {
    /**
     * Samme verdier og betydning som hos Team Tiltak. `AVBRUTT` og `ANNULLERT` settes ikke ennå, men
     * står i kontrakten så Valp håndterer dem før en sluttilstand på saken tar dem i bruk.
     */
    @Serializable
    enum class Status { KLAR_FOR_OPPSTART, GJENNOMFORES, AVSLUTTET, AVBRUTT, ANNULLERT }

    override fun toString() = "EkspertbistandDeltakelseMelding(deltakelseId=$deltakelseId, status=$status)"

    companion object {
        val json = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
    }
}

/** `<namespace>.<metadata.name>` fra topic-manifestene `nais/dev-gcp-topic-deltakelser.yaml` og `prod-gcp`. */
const val DELTAKELSER_TOPIC = "fager.ekspertbistand.deltakelser-v1"
