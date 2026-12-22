package com.omnidroid.app.testing

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Generated programs that count in memory, next to a marker that makes the counter easy to find in a state. */
object CounterRom {
    private val marker = "OMNI".toByteArray(Charsets.US_ASCII)

    /** The counter stored in a save state, right before the marker. */
    fun counterIn(state: ByteArray): Int {
        val at =
            (Int.SIZE_BYTES..state.size - marker.size).firstOrNull { start ->
                marker.indices.all { state[start + it] == marker[it] }
            } ?: error("No counter in a state of ${state.size} bytes")
        return (1..Int.SIZE_BYTES).fold(0) { value, back -> (value shl 8) or (state[at - back].toInt() and 0xff) }
    }

    /** An NROM-128 program that counts frames in 16 bits and changes the backdrop on each one. */
    fun nes(): ByteArray {
        val program =
            hex(
                "78 d8 a2 ff 9a", // sei, cld, stack
                "a9 00 85 00 85 01 85 02 85 03", // counter = 0
                "8d 00 20 8d 01 20", // no NMI, no rendering
                "a9 4f 85 04 a9 4d 85 05 a9 4e 85 06 a9 49 85 07", // marker
                "2c 02 20 10 fb", // $8025: wait for the vertical blank
                "e6 00 d0 02 e6 01", // counter++
                "a9 3f 8d 06 20 a9 00 8d 06 20 a5 00 29 3f 8d 07 20", // backdrop = counter
                "4c 25 80", // jmp $8025
            )
        val rom = ByteArray(16 + 16384 + 8192)
        hex("4e 45 53 1a 01 01").copyInto(rom)
        program.copyInto(rom, 16)
        // NMI, reset and IRQ all start the program.
        for (vector in listOf(0x3ffa, 0x3ffc, 0x3ffe)) hex("00 80").copyInto(rom, 16 + vector)
        return rom
    }

    /** A PlayStation program that counts as fast as it can. As an .exe it needs no BIOS. */
    fun psx(): ByteArray {
        val program =
            intArrayOf(
                0x3c088002, // lui t0, 0x8002
                0x3c09494e, // lui t1, 0x494e
                0x35294d4f, // ori t1, t1, 0x4d4f
                0x00005021, // move t2, zero
                0x254a0001, // 0x80010010: addiu t2, t2, 1
                0xad0a0000.toInt(), // sw t2, 0(t0), the counter
                0xad090004.toInt(), // sw t1, 4(t0), the marker
                0x08004004, // j 0x80010010
                0x00000000, // nop
            )
        val header = 2048
        val exe = ByteBuffer.allocate(header + 2048).order(ByteOrder.LITTLE_ENDIAN)
        exe.put("PS-X EXE".toByteArray(Charsets.US_ASCII))
        exe.putInt(0x10, 0x80010000.toInt()) // start
        exe.putInt(0x18, 0x80010000.toInt()) // load address
        exe.putInt(0x1c, 2048) // size
        exe.putInt(0x30, 0x801fff00.toInt()) // stack
        program.forEachIndexed { index, instruction -> exe.putInt(header + index * 4, instruction) }
        return exe.array()
    }

    private fun hex(vararg lines: String): ByteArray =
        lines.flatMap { it.split(' ') }.map { it.toInt(16).toByte() }.toByteArray()
}
