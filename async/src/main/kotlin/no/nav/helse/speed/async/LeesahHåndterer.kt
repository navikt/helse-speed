package no.nav.helse.speed.async

import com.github.navikt.tbd_libs.rapids_and_rivers.withMDC
import no.nav.sykepenger.libs.logging.navngittLogger
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericRecord
import org.apache.kafka.clients.consumer.ConsumerRecord
import java.util.UUID

class LeesahHåndterer(
    private val tømMellomlagerISpeed: (identer: Collection<String>, callId: String) -> Unit,
) {
    fun håndter(consumerRecord: ConsumerRecord<ByteArray, GenericRecord>) {
        val record = consumerRecord.value()
        val opplysningstype = record.get("opplysningstype").toString()
        val callId = UUID.randomUUID().toString()
        withMDC("callId" to callId) {
            when (opplysningstype) {
                "FOLKEREGISTERIDENTIFIKATOR_V1" -> håndterFolkeregisteridentifikatorOpplysning(record, callId)
                else -> håndterGenerellOpplysning(opplysningstype, record, callId)
            }
        }
    }

    private fun håndterFolkeregisteridentifikatorOpplysning(
        record: GenericRecord,
        callId: String,
    ) {
        sikkerlogg.info("Mottok melding om folkeregisteridentifikator", "personhendelse" to record.toString())
        val folkeregisteridentifikator = record.get("Folkeregisteridentifikator")
        if (folkeregisteridentifikator !is GenericData.Record) return
        val ident = folkeregisteridentifikator["identifikasjonsnummer"].toString()
        tømMellomlager(record, ident, callId)
    }

    private fun håndterGenerellOpplysning(
        opplysningstype: String,
        record: GenericRecord,
        callId: String,
    ) {
        sikkerlogg.info("Mottok personhendelse", "opplysningstype" to opplysningstype, "personhendelse" to record.toString())
        tømMellomlager(record, null, callId)
    }

    private fun tømMellomlager(
        record: GenericRecord,
        ident: String? = null,
        callId: String,
    ) {
        val personidenter = record.get("personidenter")

        val identer =
            buildList<String> {
                if (personidenter is List<*>) personidenter.forEach { add("$it") }
                if (ident != null) {
                    sikkerlogg.info("Sjekket om den nye identen er i listen fra før", "erIListenFraFør" to (ident in this).toString())
                    add(ident)
                }
            }
        sikkerlogg.info("Tømmer mellomlageret", "identer" to identer.joinToString())
        tømMellomlagerISpeed(identer, callId)
    }

    private companion object {
        private val sikkerlogg = navngittLogger("tjenestekall")
    }
}
