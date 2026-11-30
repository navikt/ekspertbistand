package no.nav.ekspertbistand.tiltakshistorikk

import no.nav.ekspertbistand.infrastruktur.kafkaProducerProperties
import no.nav.ekspertbistand.infrastruktur.logger
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.clients.producer.RecordMetadata

/**
 * Publiserer til [DELTAKELSER_TOPIC]. Idempotent produsent med `acks=all`. Garantien mot tap ligger i
 * [TiltakshistorikkOutbox] og [TiltakshistorikkOutboxPoller].
 */
class TiltakshistorikkProducer(
    private val producer: Producer<String, String?> = KafkaProducer(kafkaProducerProperties()),
    private val topic: String = DELTAKELSER_TOPIC,
) : AutoCloseable {
    private val log = logger()

    /** Blokkerer til meldingen er bekreftet, og kaster ved feil. `null` gir tombstone. */
    fun send(key: String, value: String?): RecordMetadata {
        val metadata = producer.send(ProducerRecord(topic, key, value)).get()
        log.info("Publiserte melding til {} partition={} offset={}", topic, metadata.partition(), metadata.offset())
        return metadata
    }

    override fun close() = producer.close()
}
