package br.com.anderson.techrace

/** Runs only on the serial executor. Never substitutes defaults or a saved phone draft. */
object EcuSettingsTransaction {
    private val editable = setOf(3, 4, 5, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 24)
    // Offset 2 is the live/manual MIX and can change independently of the editor.
    private fun same(a: ByteArray, b: ByteArray) = a.indices.all { it == 2 || a[it] == b[it] }

    fun read(exchange: (ByteArray) -> ByteArray, pause: (Long) -> Unit = { Thread.sleep(it) }): ByteArray {
        var previous: ByteArray? = null
        repeat(4) {
            val data = TechRaceProtocol.extractResponse(exchange(TechRaceProtocol.READ_SETTINGS), 1, 25)
                ?: error("Resposta EEPROM inválida: tamanho, função ou CRC")
            if (previous?.let { same(it, data) } == true) return data
            previous = data
            pause(150)
        }
        error("Leituras da EEPROM divergentes. Nenhum ajuste foi liberado para gravação.")
    }

    fun write(original: ByteArray, requested: ByteArray, exchange: (ByteArray) -> ByteArray,
              pause: (Long) -> Unit = { Thread.sleep(it) }): ByteArray {
        require(original.size == 25 && requested.size == 25)
        val fresh = read(exchange, pause)
        val desired = fresh.copyOf()
        val mask = (original[0].toInt() xor requested[0].toInt()) and 0xFC
        check(((fresh[0].toInt() xor original[0].toInt()) and mask) == 0) {
            "As opções da ECU mudaram durante a edição. Releia a EEPROM antes de gravar."
        }
        desired[0] = ((fresh[0].toInt() and mask.inv()) or (requested[0].toInt() and mask)).toByte()
        val changed = editable.filter { original[it] != requested[it] }.toMutableSet()
        // Two-byte quantities are checked and transferred as one unit.
        for (pair in listOf(4 to 5, 12 to 13, 18 to 19)) {
            if (pair.first in changed || pair.second in changed) {
                changed.add(pair.first); changed.add(pair.second)
            }
        }
        for (i in changed) {
            check(fresh[i] == original[i]) {
                "A ECU mudou no endereço 0x%02X. Releia a EEPROM antes de gravar.".format(i + 1)
            }
            desired[i] = requested[i]
        }
        val offsets = (changed + if (mask != 0) setOf(0) else emptySet()).sortedBy { if (it == 0) 100 else it }
        // Write only edited addresses. Calibration, reserved bytes and MIX are never rewritten.
        var cursor = 0
        while (cursor < offsets.size) {
            val start = offsets[cursor]
            var end = start
            cursor++
            while (cursor < offsets.size && offsets[cursor] == end + 1) { end++; cursor++ }
            val ack = exchange(TechRaceProtocol.writeEeprom(start + 1, desired.copyOfRange(start, end + 1)))
            check(TechRaceProtocol.isValidAck(ack)) { "Sem confirmação de gravação em 0x%02X".format(start + 1) }
            pause(200)
        }
        val verified = read(exchange, pause)
        check(same(desired, verified)) {
            "A releitura da EEPROM difere do esperado. Gravação não confirmada; releia os ajustes."
        }
        return verified
    }
}
