package dev.devhaul.core.transfer

import java.io.DataInputStream
import java.net.Socket

/*
 * 전송 규약. 암호화는 묶음이 맡고, 여기로는 암호화한 묶음만 지나간다.
 *
 * 받는 쪽 → 보내는 쪽: HELLO
 * 보내는 쪽 → 받는 쪽: HELLO, 묶음의 크기(8바이트), 묶음
 * 받는 쪽 → 보내는 쪽: 영수증. 묶음을 연 컴퓨터만 만들 수 있다
 */

const val DEFAULT_PORT = 52718

internal val HELLO = "devhaul transfer 1\n".toByteArray()
internal const val RECEIPT_LENGTH = 64
internal const val HELLO_TIMEOUT = 10_000

/** 상대가 같은 규약을 쓰는 devhaul 인지. 정해진 길이만 읽음 */
internal fun readHello(socket: Socket, input: DataInputStream): Boolean {
    socket.soTimeout = HELLO_TIMEOUT
    return input.readNBytes(HELLO.size).contentEquals(HELLO)
}
