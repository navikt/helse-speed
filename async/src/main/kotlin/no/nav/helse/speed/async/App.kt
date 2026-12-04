package no.nav.helse.speed.async

import com.github.navikt.tbd_libs.azure.createAzureTokenClientFromEnvironment
import com.github.navikt.tbd_libs.kafka.AivenConfig
import com.github.navikt.tbd_libs.kafka.ConsumerProducerFactory
import com.github.navikt.tbd_libs.speed.SpeedClient
import no.nav.helse.rapids_rivers.RapidApplication
import no.nav.sykepenger.libs.recordconsumer.register
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.common.serialization.ByteArrayDeserializer
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.net.http.HttpClient
import java.util.*

fun main() {
    val env = System.getenv()
    val httpClient = HttpClient.newHttpClient()

    val azure = createAzureTokenClientFromEnvironment(env)

    val kafkaConfig = AivenConfig.default
    val consumerProducerFactory = ConsumerProducerFactory(kafkaConfig)
    val speedClient = SpeedClient(httpClient, jacksonObjectMapper(), azure)

    val leesahHåndterer = LeesahHåndterer(speedClient::tømMellomlager)
    val leesahConsumer =
        consumerProducerFactory.createRecordConsumer(
            groupId = env.getValue("KAFKA_CONSUMER_GROUP_ID"),
            topics = listOf("pdl.leesah-v1"),
            keyDeserializer = ByteArrayDeserializer(),
            valueDeserializer = LeesahDeserializer(),
            properties =
                Properties().apply {
                    put("specific.avro.reader", "true")
                    put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest")
                },
            håndterer = leesahHåndterer::håndter,
        )

    RapidApplication
        .create(env, consumerProducerFactory = consumerProducerFactory)
        .apply {
            register(leesahConsumer)
        }.start()
}
