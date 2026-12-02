package no.nav.ekspertbistand.infrastruktur

import kotlinx.coroutines.*
import org.apache.kafka.clients.CommonClientConfigs
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.ConsumerRecords
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.config.SslConfigs
import org.apache.kafka.common.serialization.StringDeserializer
import org.apache.kafka.common.serialization.StringSerializer
import java.lang.System.getenv
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

enum class AutoOffsetReset(val value: String) {
    EARLIEST("earliest"),
    NONE("none"),
}

data class KafkaConsumerConfig(
    val topics: Set<String>,
    val groupId: String,
    /**
     * Default [AutoOffsetReset.NONE] slik at en consumer feiler høylytt dersom committet offset mangler,
     * i stedet for å stille hoppe over meldinger. Bruk [AutoOffsetReset.EARLIEST] kun midlertidig for
     * nye consumer groups som ikke har committet offset ennå.
     */
    val autoOffsetReset: AutoOffsetReset = AutoOffsetReset.NONE,
)

/**
 * We are subscribed to arena topics and have auto offset reset to none so that we will fail if no committed offset is found for a partition. This ensures that we won't miss any messages, but also means that we need to be able to handle the case where the consumer group is new and has no committed offsets.
 * We do this so we dont skip any messages in case of an outage.
 * We have idempotency, but only from when we started consuming the topic. We can not do a complete rebuild from start.
 * In case of missing offset we should set offset to an offset recently processed, and then restart the consumer. This will ensure that we don't miss any messages, but also means that we might process some messages twice. We should be able to handle this with our idempotency.
 *
 * En helt ny consumer group har ingen committede offsets og kan derfor ikke starte med `none`.
 * Slike consumere kan settes opp med [AutoOffsetReset.EARLIEST] via [KafkaConsumerConfig.autoOffsetReset],
 * og skal settes tilbake til [AutoOffsetReset.NONE] så snart de har committet offsets i prod.
 */
class CoroutineKafkaConsumer(
    private val config: KafkaConsumerConfig,
) {
    private val log = logger()

    private val properties = kafkaConsumerProperties(config)

    private val kafkaConsumer = KafkaConsumer<String?, String?>(properties)

    suspend fun consume(processor: ConsumerRecordProcessor) = withContext(Dispatchers.IO) {
        kafkaConsumer.use { consumer ->
            consumer.subscribe(config.topics)
            log.info("Successfully subscribed to $config")

            while (isActiveAndNotTerminating) {
                try {
                    val records = consumer.poll(1000.milliseconds.toJavaDuration())

                    if (records.any()) {
                        log.info("polled {} records {}", records.count(), config)
                        for (record in records) {
                            try {
                                processor.processRecord(record)
                            } catch (e: Exception) {
                                log.error("Feil ved prosessering av kafka-melding.", e)

                                // without seek next poll will advance the offset, regardless of autocommit=false
                                consumer.seek(TopicPartition(record.topic(), record.partition()), record.offset())

                                throw Exception("Feil ved prosessering av kafka-melding. partition=${record.partition()} offset=${record.offset()} $config", e)
                            }
                        }
                        log.info("committing offsets: {} {}", records.partitions().associateWith { tp -> records.records(tp).last().offset() }, config)
                        consumer.commitSync()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log.error("Feil ved prosessering av kafka-melding. $config", e)
                    delay(5000)
                }
            }
        }
    }
}

interface ConsumerRecordProcessor {
    suspend fun processRecord(record: ConsumerRecord<String?, String?>)
}

internal fun kafkaConsumerProperties(config: KafkaConsumerConfig): Map<String, Any?> = buildMap {
    put(ConsumerConfig.GROUP_ID_CONFIG, config.groupId)
    put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, (getenv("KAFKA_BROKERS") ?: "localhost:9092"))
    put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, "100")
    put(ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG, "60000")
    put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, config.autoOffsetReset.value)
    put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false")
    put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer::class.java.canonicalName)
    put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer::class.java.canonicalName)
    if (!getenv("KAFKA_KEYSTORE_PATH").isNullOrBlank()) {
        put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, "SSL")
        put(SslConfigs.SSL_KEYSTORE_TYPE_CONFIG, "PKCS12")
        put(SslConfigs.SSL_KEYSTORE_LOCATION_CONFIG, getenv("KAFKA_KEYSTORE_PATH"))
        put(SslConfigs.SSL_KEYSTORE_PASSWORD_CONFIG, getenv("KAFKA_CREDSTORE_PASSWORD"))
        put(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "PKCS12")
        put(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG, getenv("KAFKA_TRUSTSTORE_PATH"))
        put(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG, getenv("KAFKA_CREDSTORE_PASSWORD"))
    }
}

fun kafkaProducerProperties(): Map<String, Any?> = buildMap {
    put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, getenv("KAFKA_BROKERS") ?: "localhost:9092")
    put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer::class.java.canonicalName)
    put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer::class.java.canonicalName)
    // At-least-once uten duplikater ved retries.
    put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true)
    put(ProducerConfig.ACKS_CONFIG, "all")
    put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 1)
    if (!getenv("KAFKA_KEYSTORE_PATH").isNullOrBlank()) {
        put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, "SSL")
        put(SslConfigs.SSL_KEYSTORE_TYPE_CONFIG, "PKCS12")
        put(SslConfigs.SSL_KEYSTORE_LOCATION_CONFIG, getenv("KAFKA_KEYSTORE_PATH"))
        put(SslConfigs.SSL_KEYSTORE_PASSWORD_CONFIG, getenv("KAFKA_CREDSTORE_PASSWORD"))
        put(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "PKCS12")
        put(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG, getenv("KAFKA_TRUSTSTORE_PATH"))
        put(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG, getenv("KAFKA_CREDSTORE_PASSWORD"))
    }
}
