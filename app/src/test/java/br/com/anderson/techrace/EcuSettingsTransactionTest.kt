package br.com.anderson.techrace

import org.junit.Assert.*
import org.junit.Test

class EcuSettingsTransactionTest {
    private class Ecu {
        val bytes=ModuleSettings.editableDefaults(1.0).raw
        val writes=mutableListOf<ByteArray>()
        var ignoreWrite=false
        var corruptRead=false
        fun exchange(request:ByteArray):ByteArray {
            if(request[1].toInt()==4) {
                writes.add(request.copyOf())
                if(!ignoreWrite) request.copyOfRange(5,request.lastIndex).copyInto(bytes,request[3].toInt()-1)
                val ack=byteArrayOf(0xF3.toByte(),4)
                return ack+TechRaceProtocol.crc8(ack)
            }
            val body=byteArrayOf(0xF3.toByte(),1)+bytes
            return body+if(corruptRead) 99.toByte() else TechRaceProtocol.crc8(body)
        }
    }
    @Test fun noEditDoesNotWriteAnything() {
        val ecu=Ecu(); val original=ecu.bytes.copyOf()
        assertArrayEquals(original,EcuSettingsTransaction.write(original,original,ecu::exchange,{}))
        assertTrue(ecu.writes.isEmpty())
    }
    @Test fun changingOneFieldPreservesAllOtherBytesIncludingNewCalibrationAndMix() {
        val ecu=Ecu(); val original=ecu.bytes.copyOf()
        val desired=original.copyOf().also { it[14]=2 }
        ecu.bytes[6]=78; ecu.bytes[2]=12; ecu.bytes[0]=(ecu.bytes[0].toInt() or 3).toByte()
        val expected=ecu.bytes.copyOf().also { it[14]=2 }
        assertArrayEquals(expected,EcuSettingsTransaction.write(original,desired,ecu::exchange,{}))
        assertEquals(1,ecu.writes.size)
        assertEquals(15,ecu.writes.single()[3].toInt())
        assertEquals(1,ecu.writes.single()[4].toInt())
    }
    @Test fun flagsMergeOnlyEditedBits() {
        val ecu=Ecu(); val original=ecu.bytes.copyOf()
        val desired=original.copyOf().also { it[0]=(it[0].toInt() or 4).toByte() }
        ecu.bytes[0]=(ecu.bytes[0].toInt() or 3 or 0x10).toByte()
        val result=EcuSettingsTransaction.write(original,desired,ecu::exchange,{})
        assertEquals((original[0].toInt() or 4 or 3 or 0x10) and 255,result[0].toInt() and 255)
    }
    @Test fun concurrentEditToSameFieldIsRejectedBeforeAnyWrite() {
        val ecu=Ecu(); val original=ecu.bytes.copyOf(); val desired=original.copyOf().also { it[14]=2 }
        ecu.bytes[14]=3
        try { EcuSettingsTransaction.write(original,desired,ecu::exchange,{}); fail() } catch(_:IllegalStateException) {}
        assertTrue(ecu.writes.isEmpty()); assertEquals(3,ecu.bytes[14].toInt())
    }
    @Test fun twoByteFieldsAreAlwaysTransferredTogether() {
        val ecu=Ecu(); val original=ecu.bytes.copyOf(); val desired=original.copyOf().also { it[12]=(it[12]+1).toByte() }
        EcuSettingsTransaction.write(original,desired,ecu::exchange,{})
        assertEquals(13,ecu.writes.single()[3].toInt()); assertEquals(2,ecu.writes.single()[4].toInt())
    }
    @Test fun validAckWithoutActualStorageIsNotReportedAsSuccess() {
        val ecu=Ecu(); val original=ecu.bytes.copyOf(); val desired=original.copyOf().also { it[14]=2 }
        ecu.ignoreWrite=true
        try { EcuSettingsTransaction.write(original,desired,ecu::exchange,{}); fail() } catch(_:IllegalStateException) {}
        assertEquals(1,ecu.writes.size)
    }
    @Test fun malformedReadPreventsAllWrites() {
        val ecu=Ecu(); val original=ecu.bytes.copyOf(); ecu.corruptRead=true
        try { EcuSettingsTransaction.write(original,original,ecu::exchange,{}); fail() } catch(_:IllegalStateException) {}
        assertTrue(ecu.writes.isEmpty())
    }
    @Test fun changingSettingsOnEachReadNeverUnlocksEditor() {
        val ecu=Ecu()
        try { EcuSettingsTransaction.read({ request -> ecu.bytes[14]=(ecu.bytes[14]+1).toByte(); ecu.exchange(request) },{}); fail() } catch(_:IllegalStateException) {}
    }
    @Test fun invalidAckStopsLaterWritesAndLeavesPartialResultForReread() {
        val ecu=Ecu(); val original=ecu.bytes.copyOf(); val desired=original.copyOf().also { it[14]=2; it[24]=50 }
        try { EcuSettingsTransaction.write(original,desired,{ request ->
            val response=ecu.exchange(request)
            if(request[1].toInt()==4) byteArrayOf(1,2,3) else response
        },{}); fail() } catch(_:IllegalStateException) {}
        assertEquals(1,ecu.writes.size)
        assertEquals(original[24],ecu.bytes[24])
    }
    @Test fun liveMixtureCanChangeBetweenConfirmationReads() {
        val ecu=Ecu()
        EcuSettingsTransaction.read({ request -> ecu.bytes[2]=(ecu.bytes[2]+1).toByte(); ecu.exchange(request) },{})
    }
}
