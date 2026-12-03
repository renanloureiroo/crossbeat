import Foundation
import Testing
@testable import CrossbeatProtocol

@Suite("Vectors: framing")
struct FramingVectorTests {
    @Test("split gives the expected frames", arguments: Vectors.framing)
    func split(_ vector: Vectors.FramingVector) throws {
        let frames = try Framing.split(
            Data(hex: vector.payloadHex), messageId: vector.messageId,
            chunkSize: Framing.chunkSize(attMtu: vector.attMtu), flags: vector.flags
        )
        #expect(frames.map(\.hex) == vector.framesHex)
    }

    @Test("reassemble gives the payload", arguments: Vectors.framing)
    func reassemble(_ vector: Vectors.FramingVector) {
        var reassembler = Reassembler()
        let frames = vector.framesHex.map { Data(hex: $0) }
        var result: Data?
        for (i, frame) in frames.enumerated() {
            result = reassembler.receive(frame)
            if i < frames.count - 1 { #expect(result == nil) }
        }
        #expect(result?.hex == vector.payloadHex)
        #expect(reassembler.pendingCount == 0)
    }

    @Test("reassemble accepts chunks out of order", arguments: Vectors.framing)
    func reassembleOutOfOrder(_ vector: Vectors.FramingVector) {
        var reassembler = Reassembler()
        var result: Data?
        for frame in vector.framesHex.reversed() {
            result = reassembler.receive(Data(hex: frame))
        }
        #expect(result?.hex == vector.payloadHex)
    }

    @Test func reassembleEveryPermutation() throws {
        let vector = try #require(Vectors.framing.first { $0.framesHex.count == 3 })
        let frames = vector.framesHex
        let orders = [[0, 1, 2], [0, 2, 1], [1, 0, 2], [1, 2, 0], [2, 0, 1], [2, 1, 0]]
        for order in orders {
            var reassembler = Reassembler()
            var result: Data?
            for index in order { result = reassembler.receive(Data(hex: frames[index])) }
            #expect(result?.hex == vector.payloadHex, "order \(order)")
        }
    }

    @Test func decodedVectorPayloadIsHello() throws {
        let vector = try #require(Vectors.framing.first { $0.name == "hello_mtu23" })
        var reassembler = Reassembler()
        var payload: Data?
        for frame in vector.framesHex { payload = reassembler.receive(Data(hex: frame)) }
        let envelope = try Envelope(serializedData: try #require(payload))
        guard case .hello(let hello) = envelope.body else {
            Issue.record("expected Hello")
            return
        }
        #expect(hello.deviceName == "Galaxy Watch8")
    }
}

@Suite("Framing and reassembly")
struct FramingTests {
    @Test func headerLayout() throws {
        let frames = try Framing.split(Data([0xAA]), messageId: 0x1234, chunkSize: 10)
        #expect(frames.map(\.hex) == ["01003412" + "0001" + "aa"])
        let frame = try #require(Framing.parse(frames[0]))
        #expect(frame.messageId == 0x1234)
        #expect(frame.index == 0)
        #expect(frame.total == 1)
    }

    @Test func iosChunkSize() {
        #expect(Framing.chunkSize(maximumUpdateValueLength: 182) == 176)
        #expect(Framing.chunkSize(attMtu: 247) == 238)
        #expect(Framing.chunkSize(attMtu: 517) == 506)
    }

    @Test func splitLimits() throws {
        #expect(throws: FramingError.chunkSizeTooSmall) { try Framing.split(Data([1]), messageId: 0, chunkSize: 0) }
        let max = Data(repeating: 7, count: 255 * 4)
        #expect(try Framing.split(max, messageId: 0, chunkSize: 4).count == 255)
        #expect(throws: FramingError.messageTooLarge) {
            try Framing.split(max + Data([1]), messageId: 0, chunkSize: 4)
        }
        #expect(Framing.maxPayloadSize(chunkSize: 4) == 1020)
        #expect(try Framing.split(Data(), messageId: 9, chunkSize: 4).map(\.hex) == ["0100090000" + "01"])
    }

    @Test func dropsInvalidFrames() {
        var reassembler = Reassembler()
        #expect(reassembler.receive(Data(hex: "0200000000010801")) == nil)  // unknown ver
        #expect(reassembler.receive(Data(hex: "0100000000")) == nil)  // too short
        #expect(reassembler.receive(Data(hex: "010000000000")) == nil)  // total 0
        #expect(reassembler.receive(Data(hex: "01000000020208")) == nil)  // idx >= total
        #expect(reassembler.pendingCount == 0)
    }

    @Test func flagsAreIgnored() {
        var reassembler = Reassembler()
        #expect(reassembler.receive(Data(hex: "01ff000000010801"))?.hex == "0801")
    }

    @Test func dropsIncompleteAfterTimeout() throws {
        let payload = Data((0..<30).map { UInt8($0) })
        let frames = try Framing.split(payload, messageId: 5, chunkSize: 10)
        let start = Date(timeIntervalSince1970: 1_000)
        var reassembler = Reassembler()
        #expect(reassembler.receive(frames[0], now: start) == nil)
        #expect(reassembler.receive(frames[1], now: start.addingTimeInterval(9)) == nil)
        // 10 s after the last chunk is still within the window
        #expect(reassembler.receive(frames[2], now: start.addingTimeInterval(19)) == payload)

        var late = Reassembler()
        #expect(late.receive(frames[0], now: start) == nil)
        #expect(late.receive(frames[1], now: start.addingTimeInterval(1)) == nil)
        // more than 10 s without a chunk: the partial message is gone
        #expect(late.receive(frames[2], now: start.addingTimeInterval(11.5)) == nil)
        #expect(late.pendingCount == 1)
        late.purgeExpired(now: start.addingTimeInterval(30))
        #expect(late.pendingCount == 0)
    }

    @Test func indexZeroRestartsMessage() throws {
        let old = try Framing.split(Data(repeating: 1, count: 30), messageId: 7, chunkSize: 10)
        let new = try Framing.split(Data(repeating: 2, count: 30), messageId: 7, chunkSize: 10)
        var reassembler = Reassembler()
        #expect(reassembler.receive(old[0]) == nil)
        #expect(reassembler.receive(old[1]) == nil)
        // a new idx 0 with the same msg_id starts over: old chunks are dropped
        #expect(reassembler.receive(new[0]) == nil)
        #expect(reassembler.receive(new[1]) == nil)
        #expect(reassembler.receive(new[2]) == Data(repeating: 2, count: 30))
    }

    @Test func differentTotalRestartsMessage() throws {
        let old = try Framing.split(Data(repeating: 1, count: 30), messageId: 7, chunkSize: 10)
        let new = try Framing.split(Data(repeating: 2, count: 20), messageId: 7, chunkSize: 10)
        var reassembler = Reassembler()
        #expect(reassembler.receive(old[1]) == nil)
        #expect(reassembler.receive(new[1]) == nil)
        #expect(reassembler.receive(new[0]) == Data(repeating: 2, count: 20))
    }

    @Test func interleavedMessages() throws {
        let a = try Framing.split(Data(repeating: 0xA, count: 25), messageId: 1, chunkSize: 10)
        let b = try Framing.split(Data(repeating: 0xB, count: 15), messageId: 2, chunkSize: 10)
        var reassembler = Reassembler()
        #expect(reassembler.receive(a[0]) == nil)
        #expect(reassembler.receive(b[1]) == nil)
        #expect(reassembler.receive(a[2]) == nil)
        #expect(reassembler.receive(b[0]) == Data(repeating: 0xB, count: 15))
        #expect(reassembler.receive(a[1]) == Data(repeating: 0xA, count: 25))
    }

    @Test func messageIdRolls() {
        var ids = MessageIdGenerator(start: 65534)
        #expect([ids.next(), ids.next(), ids.next()] == [65534, 65535, 0])
    }

    @Test func largeEnvelopeRoundTrip() throws {
        let contacts = (0..<20).map { i in
            Contact(id: "id-\(i)", displayName: "Contato \(i) ção", phones: [PhoneNumber(label: "mobile", number: "+55 11 9\(i)")])
        }
        let envelope = Envelope(body: .contactsList(ContactsList(contacts: contacts, last: true)))
        let frames = try Framing.split(envelope.serializedData(), messageId: 300, chunkSize: Framing.chunkSize(maximumUpdateValueLength: 20))
        var reassembler = Reassembler()
        var payload: Data?
        for frame in frames.shuffled() { payload = reassembler.receive(frame) ?? payload }
        #expect(try Envelope(serializedData: try #require(payload)) == envelope)
    }
}
