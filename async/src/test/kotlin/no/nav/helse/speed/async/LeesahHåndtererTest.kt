package no.nav.helse.speed.async

import no.nav.sykepenger.libs.testing.testdata.lagIdentitetsnummer
import org.apache.avro.Schema
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericRecord
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LeesahHåndtererTest {
    private val tømteIdenter = mutableListOf<Collection<String>>()
    private val håndterer = LeesahHåndterer { identer, _ -> tømteIdenter.add(identer) }

    @Test
    fun `tømmer mellomlageret for personidentene og den nye identen ved ny folkeregisteridentifikator`() {
        val personident = lagIdentitetsnummer().toString()
        val nyIdent = lagIdentitetsnummer().toString()

        håndterer.håndter(lagPersonhendelse("FOLKEREGISTERIDENTIFIKATOR_V1", listOf(personident), identifikasjonsnummer = nyIdent))

        assertEquals(listOf(listOf(personident, nyIdent)), tømteIdenter)
    }

    @Test
    fun `tømmer mellomlageret for personidentene ved andre opplysningstyper`() {
        val personidenter = listOf(lagIdentitetsnummer().toString(), lagIdentitetsnummer().toString())

        håndterer.håndter(lagPersonhendelse("NAVN_V1", personidenter))

        assertEquals(listOf(personidenter), tømteIdenter)
    }

    @Test
    fun `tømmer ikke mellomlageret når folkeregisteridentifikatoren mangler`() {
        håndterer.håndter(lagPersonhendelse("FOLKEREGISTERIDENTIFIKATOR_V1", listOf(lagIdentitetsnummer().toString())))

        assertEquals(emptyList<Collection<String>>(), tømteIdenter)
    }

    @Test
    fun `kaster feilen videre når tømming av mellomlageret feiler`() {
        val feil = IllegalStateException("speed er nede")
        val håndterer = LeesahHåndterer { _, _ -> throw feil }

        val kastet = assertThrows<IllegalStateException> { håndterer.håndter(lagPersonhendelse("NAVN_V1", listOf(lagIdentitetsnummer().toString()))) }

        assertSame(feil, kastet)
    }

    private fun lagPersonhendelse(
        opplysningstype: String,
        personidenter: List<String>,
        identifikasjonsnummer: String? = null,
    ): ConsumerRecord<ByteArray, GenericRecord> {
        val personhendelse =
            GenericData.Record(skjema).apply {
                put("opplysningstype", opplysningstype)
                put("personidenter", personidenter)
                if (identifikasjonsnummer != null) {
                    put(
                        "Folkeregisteridentifikator",
                        GenericData.Record(folkeregisteridentifikatorSkjema).apply {
                            put("identifikasjonsnummer", identifikasjonsnummer)
                        },
                    )
                }
            }
        return ConsumerRecord("pdl.leesah-v1", 0, 0, ByteArray(0), personhendelse)
    }

    private companion object {
        private val skjema = Schema.Parser().parse(LeesahHåndtererTest::class.java.getResourceAsStream("/pdl/Personhendelse_V6.avsc"))
        private val folkeregisteridentifikatorSkjema =
            skjema
                .getField("Folkeregisteridentifikator")
                .schema()
                .types
                .single { it.type == Schema.Type.RECORD }
    }
}
