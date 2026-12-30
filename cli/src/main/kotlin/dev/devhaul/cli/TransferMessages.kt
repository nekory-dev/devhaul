package dev.devhaul.cli

/** send 와 receive 명령의 문장. */
interface TransferMessages {
    val sendHelp: String
    val receiveHelp: String
    val addressHelp: String
    fun noSpace(needed: String): String

    val noNetwork: String
    fun cannotListen(reason: String): String
    fun ready(size: String): String
    val runThis: String
    val typeCode: String
    fun otherAddresses(addresses: String): String
    val firewall: String
    fun waiting(minutes: Long): String
    fun connected(address: String): String
    fun interrupted(address: String): String
    val timedOut: String
    val sent: String

    val badAddress: String
    val optionsNeeded: String
    val askCode: String

    /** @param words 목록에 없는 단어. 비어 있으면 단어 수가 다름 */
    fun badCode(words: List<String>): String
    val notSender: String
    fun refused(address: String): String
    fun cannotConnect(address: String): String
    fun receiving(size: String): String
    val receiveFailed: String
    val wrongCode: String
    fun askFolder(default: String): String
    val badFolder: String
    val cannotTell: String
}

object EnglishTransfer : TransferMessages {
    override val sendHelp = "Send your projects, encrypted, to a new computer on the same network. Run devhaul receive there."
    override val receiveHelp = "Receive projects from devhaul send on the old computer, check them and restore them."
    override val addressHelp = "Address that devhaul send shows, such as 192.168.0.12"
    override fun noSpace(needed: String) = "Not enough free space for a temporary encrypted file: needs $needed. Nothing was written."

    override val noNetwork = "This computer is not on a network. Connect it, or use devhaul pack and carry the file."
    override fun cannotListen(reason: String) = "Could not open a port for the new computer: $reason"
    override fun ready(size: String) = "Ready to send ($size). Leave this window open and go to the new computer."
    override val runThis = "Run this in a terminal on the new computer:"
    override val typeCode = "When it asks for the code, type this:"
    override fun otherAddresses(addresses: String) = "If it cannot connect, try another address of this computer: $addresses"
    override val firewall = "If Windows asks about the firewall, allow access on private networks."
    override fun waiting(minutes: Long) =
        "Waiting for the new computer. Stops after $minutes minutes without a connection, or press Ctrl+C."
    override fun connected(address: String) = "Sending to $address"
    override fun interrupted(address: String) = "$address disconnected before it finished. You can run devhaul receive again with the same code."
    override val timedOut = "Nobody connected in time, so it stopped. Run devhaul send again for a new code."
    override val sent = "The new computer restored the projects. Check them there before you erase this computer."

    override val badAddress = "Cannot read this address. Type it as devhaul send shows it, such as 192.168.0.12"
    override val optionsNeeded = "Outside a terminal, add --to <folder> and --yes."
    override val askCode = "Code shown on the old computer: "
    override fun badCode(words: List<String>) =
        if (words.isEmpty()) "The code has six words. Type all of them." else "Not in the word list, please check: ${words.joinToString()}"
    override val notSender = "Something else answered at this address, or the two computers have different versions of devhaul."
    override fun refused(address: String) =
        "devhaul send is not running at $address. Start it on the old computer and use the address and the code it shows. The code is new every time."
    override fun cannotConnect(address: String) =
        "Could not connect to $address. Check that devhaul send is still running, that both computers are on the same network, " +
            "and that the firewall of the old computer allows it. Some office and public networks block this. Then use devhaul pack and carry the file."
    override fun receiving(size: String) = "Receiving $size"
    override val receiveFailed = "The connection was lost, or the disk is full. No project was written. Run the same command again."
    override val wrongCode = "The code does not match. No project was written."
    override fun askFolder(default: String) = "Folder to restore into [$default]: "
    override val badFolder = "This is not a folder name. Please type it again."
    override val cannotTell = "Restored, but the old computer could not be told. You can stop devhaul send there."
}

object KoreanTransfer : TransferMessages {
    override val sendHelp = "프로젝트를 암호화해 같은 네트워크의 새 컴퓨터로 보낸다. 새 컴퓨터에서는 devhaul receive 를 실행한다."
    override val receiveHelp = "옛 컴퓨터의 devhaul send 에서 프로젝트를 받아 확인하고 복원한다."
    override val addressHelp = "devhaul send 가 보여 준 주소. 예: 192.168.0.12"
    override fun noSpace(needed: String) = "암호화한 임시 파일을 둘 용량이 부족하다. 필요한 용량 $needed. 아무것도 쓰지 않았다."

    override val noNetwork = "네트워크에 연결되어 있지 않다. 연결하거나, devhaul pack 으로 묶어 파일을 옮긴다."
    override fun cannotListen(reason: String) = "새 컴퓨터가 접속할 포트를 열지 못했다: $reason"
    override fun ready(size: String) = "보낼 준비가 됐다 ($size). 이 창은 그대로 두고 새 컴퓨터에서 한다."
    override val runThis = "새 컴퓨터의 터미널에서 실행한다:"
    override val typeCode = "코드를 물으면 이것을 입력한다:"
    override fun otherAddresses(addresses: String) = "접속되지 않으면 이 컴퓨터의 다른 주소로 해 본다: $addresses"
    override val firewall = "Windows 가 방화벽을 물으면 개인 네트워크에서 허용한다."
    override fun waiting(minutes: Long) = "새 컴퓨터를 기다리는 중. 연결 없이 ${minutes}분이 지나면 끝난다. 멈추려면 Ctrl+C 를 누른다."
    override fun connected(address: String) = "보내는 중: $address"
    override fun interrupted(address: String) = "$address 의 연결이 끝나기 전에 끊겼다. 같은 코드로 devhaul receive 를 다시 실행할 수 있다."
    override val timedOut = "시간 안에 접속한 컴퓨터가 없어 끝냈다. devhaul send 를 다시 실행하면 새 코드가 나온다."
    override val sent = "새 컴퓨터가 복원을 마쳤다. 이 컴퓨터를 지우기 전에 새 컴퓨터에서 확인한다."

    override val badAddress = "주소를 읽을 수 없다. devhaul send 가 보여 준 대로 적는다. 예: 192.168.0.12"
    override val optionsNeeded = "터미널이 아니면 --to <폴더> 와 --yes 를 붙인다."
    override val askCode = "옛 컴퓨터에 나온 코드: "
    override fun badCode(words: List<String>) =
        if (words.isEmpty()) "코드는 단어 6개이다. 모두 입력한다." else "코드에 쓰지 않는 단어가 있다. 다시 확인한다: ${words.joinToString()}"
    override val notSender = "이 주소에서 다른 프로그램이 답했거나, 두 컴퓨터의 devhaul 버전이 다르다."
    override fun refused(address: String) =
        "$address 에 켜져 있는 devhaul send 가 없다. 옛 컴퓨터에서 실행하고, 거기에 나온 주소와 코드를 쓴다. 코드는 실행할 때마다 바뀐다."
    override fun cannotConnect(address: String) =
        "$address 에 접속하지 못했다. devhaul send 가 켜져 있는지, 두 컴퓨터가 같은 네트워크에 있는지, 옛 컴퓨터의 방화벽이 허용하는지 확인한다. " +
            "회사나 공용 네트워크는 막혀 있을 수 있다. 그때는 devhaul pack 으로 묶어 파일을 옮긴다."
    override fun receiving(size: String) = "받는 중: $size"
    override val receiveFailed = "연결이 끊겼거나 디스크가 가득 찼다. 프로젝트는 쓰지 않았다. 같은 명령을 다시 실행한다."
    override val wrongCode = "코드가 맞지 않는다. 프로젝트는 쓰지 않았다."
    override fun askFolder(default: String) = "복원할 폴더 [$default]: "
    override val badFolder = "폴더 이름으로 쓸 수 없다. 다시 입력한다."
    override val cannotTell = "복원했지만 옛 컴퓨터에 알리지 못했다. 옛 컴퓨터의 devhaul send 는 꺼도 된다."
}
