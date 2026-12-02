package no.nav.ekspertbistand.oebs.integration

import no.nav.ekspertbistand.infrastruktur.kafkaProducerProperties
import no.nav.ekspertbistand.infrastruktur.logger
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.clients.producer.RecordMetadata

/**
 * Full topic-navn = `<namespace>.<metadata.name>` = `fager.ekspertbistand.bestillinger-v1`.
 * Samme streng i dev og prod; pool/cluster skiller miljøene (se topic-manifestene under `nais/`).
 */
const val BESTILLINGER_TOPIC = "fager.ekspertbistand.bestillinger-v1"

/**
 * Tynn innpakning rundt [KafkaProducer] for utgående tiltaksøkonomi-meldinger.
 *
 * Produsenten er idempotent (`enable.idempotence=true`, `acks=all`) slik at en retry etter en
 * tvetydig feil ikke gir duplikat på topicen. Selve at-least-once-garantien og feiltoleransen mot
 * Kafka-nedetid ligger i outbox-en ([no.nav.ekspertbistand.oebs.model.OebsOutbox]) — denne klassen gjør kun selve publiseringen.
 * Se topic-manifestene under `nais/` (dev/prod-gcp-topic-bestillinger.yaml).
 */
class TiltaksokonomiProducer(
    private val producer: Producer<String, String> = KafkaProducer(kafkaProducerProperties()),
    private val topic: String = BESTILLINGER_TOPIC,
) : AutoCloseable {
    private val log = logger()

    /**
     * Publiserer og blokkerer til meldingen er bekreftet av alle in-sync replicas.
     * Kaster ved feil slik at outbox-en beholder raden og prøver igjen senere.
     */
    fun send(key: String, value: String): RecordMetadata {
        val metadata = producer.send(ProducerRecord(topic, key, value)).get()
        log.info(
            "Publiserte melding til {} partition={} offset={}",
            topic,
            metadata.partition(),
            metadata.offset(),
        )
        return metadata
    }

    override fun close() = producer.close()
}
