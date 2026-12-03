import Foundation
import Testing
@testable import CrossbeatProtocol

@Suite("Health mapping")
struct HealthMappingTests {
    @Test func quantityTypes() {
        #expect(HealthMapping.kind(for: .heartRate) == .quantity(identifier: "HKQuantityTypeIdentifierHeartRate", unit: "count/min"))
        #expect(HealthMapping.kind(for: .steps) == .quantity(identifier: "HKQuantityTypeIdentifierStepCount", unit: "count"))
        #expect(HealthMapping.kind(for: .activeCalories) == .quantity(identifier: "HKQuantityTypeIdentifierActiveEnergyBurned", unit: "kcal"))
        #expect(HealthMapping.kind(for: .distance) == .quantity(identifier: "HKQuantityTypeIdentifierDistanceWalkingRunning", unit: "m"))
        #expect(HealthMapping.kind(for: .floors) == .quantity(identifier: "HKQuantityTypeIdentifierFlightsClimbed", unit: "count"))
        #expect(HealthMapping.kind(for: .spo2) == .quantity(identifier: "HKQuantityTypeIdentifierOxygenSaturation", unit: "%"))
        #expect(HealthMapping.kind(for: .sleepStage) == .category(identifier: "HKCategoryTypeIdentifierSleepAnalysis"))
        #expect(HealthMapping.kind(for: .unspecified) == nil)
        #expect(HealthMapping.kind(for: .unrecognized(99)) == nil)
        #expect(HealthMapping.identifier(for: .steps) == "HKQuantityTypeIdentifierStepCount")
    }

    @Test func sleepStages() {
        #expect(HealthMapping.sleepValue(for: .awake) == SleepAnalysisValue(name: "awake", rawValue: 2))
        #expect(HealthMapping.sleepValue(for: .light) == SleepAnalysisValue(name: "asleepCore", rawValue: 3))
        #expect(HealthMapping.sleepValue(for: .deep) == SleepAnalysisValue(name: "asleepDeep", rawValue: 4))
        #expect(HealthMapping.sleepValue(for: .rem) == SleepAnalysisValue(name: "asleepREM", rawValue: 5))
        #expect(HealthMapping.sleepValue(for: .unspecified)?.name == "asleepUnspecified")
        #expect(HealthMapping.sleepValue(for: .unrecognized(9)) == nil)
        #expect(HealthMapping.sleepStage(fromValue: 3) == .deep)
        #expect(HealthMapping.sleepStage(fromValue: 2.5) == nil)
        #expect(HealthMapping.sleepStage(fromValue: .nan) == nil)
    }

    @Test func workoutTypes() {
        let expected: [(WorkoutType, String, UInt)] = [
            (.walking, "walking", 52), (.running, "running", 37), (.cycling, "cycling", 13),
            (.swimming, "swimming", 46), (.strength, "traditionalStrengthTraining", 50), (.yoga, "yoga", 57),
            (.hiking, "hiking", 24), (.elliptical, "elliptical", 16), (.rowing, "rowing", 35),
            (.unspecified, "other", 3000), (.unrecognized(77), "other", 3000),
        ]
        for (type, name, raw) in expected {
            #expect(HealthMapping.workoutActivity(for: type) == WorkoutActivity(name: name, rawValue: raw))
        }
        #expect(HealthMapping.workoutDistanceIdentifier(for: .running) == "HKQuantityTypeIdentifierDistanceWalkingRunning")
        #expect(HealthMapping.workoutDistanceIdentifier(for: .cycling) == "HKQuantityTypeIdentifierDistanceCycling")
        #expect(HealthMapping.workoutDistanceIdentifier(for: .swimming) == "HKQuantityTypeIdentifierDistanceSwimming")
        #expect(HealthMapping.workoutDistanceIdentifier(for: .yoga) == nil)
    }

    @Test func epochMilliseconds() {
        #expect(Date(epochMilliseconds: 1_764_230_400_500).timeIntervalSince1970 == 1_764_230_400.5)
    }
}

@Suite("Source selection and batch plan")
struct HealthPlanTests {
    @Test func defaultIsWatchForStepsAndDistance() {
        let selection = SourceSelection()
        #expect(selection.steps == .watch)
        #expect(selection.distance == .watch)
        #expect(selection.accepts(type: .steps, source: .watchHealthServices))
        #expect(!selection.accepts(type: .steps, source: .samsungHealth))
        #expect(selection.accepts(type: .steps, source: .unspecified))
        #expect(selection.accepts(type: .distance, source: .watchHealthServices))
        #expect(!selection.accepts(type: .distance, source: .samsungHealth))
        #expect(selection.accepts(type: .sleepStage, source: .samsungHealth))
        #expect(selection.accepts(type: .heartRate, source: .watchHealthServices))
    }

    /// Spec 006, US2: the watch does not send active calories, Samsung Health does.
    @Test func defaultIsSamsungHealthForActiveCalories() {
        let selection = SourceSelection()
        #expect(selection.activeCalories == .samsungHealth)
        #expect(selection.accepts(type: .activeCalories, source: .samsungHealth))
        #expect(!selection.accepts(type: .activeCalories, source: .watchHealthServices))
        #expect(!selection.accepts(type: .activeCalories, source: .unspecified))
    }

    /// A choice stored before the default changed is kept as it was saved.
    @Test func storedSelectionIsKept() throws {
        let stored = Data(#"{"steps":"samsungHealth","activeCalories":"watch","distance":"watch"}"#.utf8)
        let selection = try JSONDecoder().decode(SourceSelection.self, from: stored)
        #expect(selection == SourceSelection(steps: .samsungHealth, activeCalories: .watch, distance: .watch))
        #expect(selection.accepts(type: .activeCalories, source: .watchHealthServices))
    }

    @Test func defaultPlanWritesSamsungActiveCalories() {
        let fromSamsung = HealthSample(syncId: "sh:3:0:3600000", syncVersion: 1, type: .activeCalories, startEpochMs: 0, endEpochMs: 3_600_000, value: 120, source: .samsungHealth)
        let fromWatch = HealthSample(syncId: "w", syncVersion: 1, type: .activeCalories, startEpochMs: 0, endEpochMs: 3_600_000, value: 300, source: .watchHealthServices)
        let plan = HealthBatchPlan(batch: HealthBatch(samples: [fromSamsung, fromWatch]), selection: SourceSelection())
        #expect(plan.samples.map(\.syncId) == ["sh:3:0:3600000"])
        #expect(plan.skipped.map(\.syncId) == ["w"])
        #expect(plan.skipped.map(\.reason) == [.sourcePreference])
    }

    @Test func samsungPreference() {
        let selection = SourceSelection(steps: .samsungHealth, activeCalories: .watch, distance: .samsungHealth)
        #expect(selection.accepts(type: .steps, source: .samsungHealth))
        #expect(!selection.accepts(type: .steps, source: .watchHealthServices))
        #expect(selection.accepts(type: .activeCalories, source: .watchHealthServices))
        #expect(!selection.accepts(type: .distance, source: .unspecified))
        #expect(!selection.accepts(type: .distance, source: .unrecognized(5)))
    }

    @Test func selectionIsCodable() throws {
        let selection = SourceSelection(steps: .samsungHealth)
        let data = try JSONEncoder().encode(selection)
        #expect(try JSONDecoder().decode(SourceSelection.self, from: data) == selection)
    }

    @Test func planSplitsBatch() {
        let hr = HealthSample(syncId: "hr", syncVersion: 1, type: .heartRate, startEpochMs: 10, endEpochMs: 10, value: 72, source: .watchHealthServices)
        let stepsWatch = HealthSample(syncId: "sw", syncVersion: 1, type: .steps, startEpochMs: 0, endEpochMs: 60, value: 10, source: .watchHealthServices)
        let stepsSamsung = HealthSample(syncId: "ss", syncVersion: 1, type: .steps, startEpochMs: 0, endEpochMs: 60, value: 12, source: .samsungHealth)
        let backwards = HealthSample(syncId: "bad1", type: .steps, startEpochMs: 60, endEpochMs: 0, value: 1)
        let negative = HealthSample(syncId: "bad2", type: .distance, startEpochMs: 0, endEpochMs: 1, value: -1)
        let spo2 = HealthSample(syncId: "bad3", type: .spo2, startEpochMs: 0, endEpochMs: 0, value: 97)
        let sleep = HealthSample(syncId: "sl", syncVersion: 2, type: .sleepStage, startEpochMs: 0, endEpochMs: 1, value: 4, source: .samsungHealth)
        let badSleep = HealthSample(syncId: "bad4", type: .sleepStage, startEpochMs: 0, endEpochMs: 1, value: 8)
        let unknown = HealthSample(syncId: "bad5", type: .unrecognized(42), startEpochMs: 0, endEpochMs: 1, value: 1)
        let run = Workout(syncId: "w", syncVersion: 1, type: .running, startEpochMs: 0, endEpochMs: 1000, activeCaloriesKcal: 10, distanceM: 100)
        let badRun = Workout(syncId: "w2", type: .running, startEpochMs: 1000, endEpochMs: 1000)

        let plan = HealthBatchPlan(
            batch: HealthBatch(samples: [hr, stepsWatch, stepsSamsung, backwards, negative, spo2, sleep, badSleep, unknown], workouts: [run, badRun]),
            selection: SourceSelection()
        )
        #expect(plan.samples.map(\.syncId) == ["hr", "sw", "sl"])
        #expect(plan.workouts.map(\.syncId) == ["w"])
        #expect(plan.skipped.filter { $0.reason == .sourcePreference }.map(\.syncId) == ["ss"])
        #expect(plan.skipped.filter { $0.reason == .invalid }.map(\.syncId) == ["bad1", "bad2", "bad3", "bad4", "bad5", "w2"])
    }
}

@Suite("Contacts paging")
struct ContactsPagingTests {
    private func contact(_ i: Int, phones: Int = 1) -> Contact {
        Contact(id: "\(i)", displayName: "C\(i)", phones: (0..<phones).map { PhoneNumber(label: "mobile", number: "+55 \(i)\($0)") })
    }

    @Test func emptyListGivesOneLastPage() {
        #expect(ContactsPaging.pages([]) == [ContactsList(contacts: [], last: true)])
    }

    @Test func contactsWithoutNumbersAreSkipped() {
        let noPhone = contact(1, phones: 0)
        let blank = Contact(id: "2", displayName: "Blank", phones: [PhoneNumber(label: "home", number: "  ")])
        let pages = ContactsPaging.pages([noPhone, blank, contact(3)])
        #expect(pages == [ContactsList(contacts: [contact(3)], last: true)])
        #expect(ContactsPaging.pages([noPhone]) == [ContactsList(contacts: [], last: true)])
    }

    @Test(arguments: [(1, 1), (19, 1), (20, 1), (21, 2), (40, 2), (41, 3), (200, 10)])
    func pageCounts(count: Int, pages expected: Int) {
        let contacts = (0..<count).map { contact($0) }
        let pages = ContactsPaging.pages(contacts)
        #expect(pages.count == expected)
        #expect(pages.allSatisfy { $0.contacts.count <= 20 })
        #expect(pages.map(\.last) == Array(repeating: false, count: expected - 1) + [true])
        #expect(pages.flatMap(\.contacts) == contacts)
    }

    @Test func everyPageFitsInOneMessage() throws {
        let contacts = (0..<20).map { i in
            Contact(id: UUID().uuidString, displayName: String(repeating: "Nome Longo ", count: 6),
                    phones: (0..<3).map { PhoneNumber(label: "_$!<Mobile>!$_", number: "+55 11 91234-567\($0)") })
        }
        // with the smallest notification size (20 bytes -> 14-byte chunks) a full page is too big
        let limit = Framing.maxPayloadSize(chunkSize: 14)
        #expect(ContactsPaging.pages(contacts).count == 1)
        let pages = ContactsPaging.pages(contacts, maxEncodedSize: limit)
        #expect(pages.count > 1)
        #expect(pages.flatMap(\.contacts) == contacts)
        #expect(pages.map(\.last) == Array(repeating: false, count: pages.count - 1) + [true])
        for page in pages {
            #expect(Envelope(body: .contactsList(page)).serializedBytes().count <= limit)
        }
        // a generous limit keeps pages of 20
        #expect(ContactsPaging.pages(contacts, maxEncodedSize: 60_000).count == 1)
    }
}

@Suite("Battery and negotiation")
struct CompanionPolicyTests {
    @Test func batteryReport() {
        let last = DeviceStatus(batteryPercent: 80, charging: false)
        #expect(BatteryReportPolicy.shouldReport(lastSent: nil, current: last))
        #expect(!BatteryReportPolicy.shouldReport(lastSent: last, current: DeviceStatus(batteryPercent: 76)))
        #expect(BatteryReportPolicy.shouldReport(lastSent: last, current: DeviceStatus(batteryPercent: 75)))
        #expect(BatteryReportPolicy.shouldReport(lastSent: last, current: DeviceStatus(batteryPercent: 85)))
        #expect(BatteryReportPolicy.shouldReport(lastSent: last, current: DeviceStatus(batteryPercent: 80, charging: true)))
    }

    @Test func negotiation() {
        let local = Hello(appVersion: "1", supportedVersions: [1], capabilities: [.health, .findDevice, .camera, .contacts, .notificationFilter])
        let remote = Hello(appVersion: "1", supportedVersions: [1, 2], capabilities: [.health, .findDevice, .contacts, .unrecognized(9), .unspecified])
        let result = Negotiation(local: local, remote: remote)
        #expect(result.version == 1)
        #expect(result.capabilities == [.health, .findDevice, .contacts])

        let incompatible = Negotiation(local: local, remote: Hello(appVersion: "9", supportedVersions: [2]))
        #expect(incompatible.version == nil)
    }
}

@Suite("Sleep replacement")
struct SleepReplacementTests {
    private func stage(_ id: String, _ start: Int64, _ end: Int64, version: UInt32, value: Double = 2) -> HealthSample {
        HealthSample(syncId: id, syncVersion: version, type: .sleepStage, startEpochMs: start, endEpochMs: end, value: value, source: .samsungHealth)
    }

    private func stored(_ id: String, _ syncId: String?, _ start: Int64, _ end: Int64, version: UInt32?) -> SleepReplacement.StoredSample {
        SleepReplacement.StoredSample(id: id, syncId: syncId, syncVersion: version, startEpochMs: start, endEpochMs: end)
    }

    @Test func deletesOverlappingOlderStagesWithOtherIds() {
        let batch = [stage("sh:6:100:200", 100, 200, version: 2), stage("sh:6:200:350", 200, 350, version: 2)]
        let old = [
            stored("a", "sh:6:90:180", 90, 180, version: 1),     // overlaps, other id, lower version: delete
            stored("b", "sh:6:100:200", 100, 200, version: 1),   // same id as the batch: HealthKit replaces it
            stored("c", "sh:6:180:260", 180, 260, version: 2),   // same version: keep
            stored("d", "sh:6:350:400", 350, 400, version: 1),   // only touches the last stage: keep
            stored("e", "sh:6:10:90", 10, 90, version: 1),       // no overlap: keep
            stored("f", nil, 120, 130, version: nil),            // no version: keep
            stored("g", nil, 300, 310, version: 1),              // no sync id, older: delete
            stored("h", "sh:6:340:360", 340, 360, version: 3),   // newer than the batch: keep
        ]
        #expect(SleepReplacement.samplesToDelete(stored: old, batchSamples: batch) == ["a", "g"])
    }

    @Test func versionComparedWithTheOverlappingStage() {
        let batch = [stage("n1", 0, 100, version: 1), stage("n2", 100, 200, version: 5)]
        let old = [stored("x", "o1", 10, 20, version: 3), stored("y", "o2", 150, 160, version: 3)]
        #expect(SleepReplacement.samplesToDelete(stored: old, batchSamples: batch) == ["y"])
    }

    @Test func idsOfNonSleepSamplesInTheBatchCount() {
        let hr = HealthSample(syncId: "shared", syncVersion: 1, type: .heartRate, startEpochMs: 0, endEpochMs: 0, value: 60)
        let batch = [hr, stage("n", 0, 100, version: 2)]
        #expect(SleepReplacement.samplesToDelete(stored: [stored("x", "shared", 0, 50, version: 1)], batchSamples: batch).isEmpty)
    }

    @Test func noSleepInBatch() {
        let hr = HealthSample(syncId: "hr", syncVersion: 9, type: .heartRate, startEpochMs: 0, endEpochMs: 100, value: 60)
        #expect(SleepReplacement.samplesToDelete(stored: [stored("x", "o", 0, 100, version: 1)], batchSamples: [hr]).isEmpty)
        #expect(SleepReplacement.queryRange(for: [hr]) == nil)
    }

    @Test func queryRangeCoversAllStages() {
        let batch = [stage("a", 500, 900, version: 1), stage("b", 100, 300, version: 1)]
        #expect(SleepReplacement.queryRange(for: batch) == 100...900)
    }
}

@Suite("App catalog")
struct AppCatalogTests {
    @Test func mutedRoundTrip() throws {
        let catalog = AppCatalog(apps: [AppInfo(appId: "a", displayName: "A"), AppInfo(appId: "b", displayName: "B", muted: true)])
        let decoded = try AppCatalog(serializedBytes: catalog.serializedBytes())
        #expect(decoded == catalog)
        #expect(decoded.apps.map(\.muted) == [false, true])
    }
}

@Suite("Preview pacing")
struct PreviewPacerTests {
    /// A clock the test moves by hand.
    private final class ManualClock: @unchecked Sendable {
        var now: TimeInterval = 100
    }

    private func pacer(_ clock: ManualClock) -> PreviewPacer {
        PreviewPacer(clock: { clock.now })
    }

    /// A frame that must be allowed.
    private func begin(_ pacer: inout PreviewPacer) throws -> PreviewPacer.Ticket {
        let ticket = pacer.begin()
        return try #require(ticket)
    }

    @Test func firstFrameIsAllowed() {
        var pacer = pacer(ManualClock())
        #expect(!pacer.isInFlight)
        #expect(pacer.begin() != nil)
        #expect(pacer.isInFlight)
    }

    @Test func nothingIsAllowedWhileAFrameIsInFlight() {
        let clock = ManualClock()
        var pacer = pacer(clock)
        #expect(pacer.begin() != nil)
        clock.now += 10  // long after the interval: still waiting for the link
        #expect(pacer.begin() == nil)
        #expect(pacer.isInFlight)
    }

    @Test func handedOffFrameStillWaitsForTheInterval() throws {
        let clock = ManualClock()
        var pacer = pacer(clock)
        let ticket = try begin(&pacer)
        clock.now += 0.05
        pacer.finish(ticket)
        #expect(!pacer.isInFlight)
        #expect(pacer.begin() == nil)  // only 50 ms since the previous frame started
        clock.now += 0.149
        #expect(pacer.begin() == nil)  // 199 ms
        clock.now += 0.002
        #expect(pacer.begin() != nil)  // 201 ms
    }

    @Test func slowLinkSetsTheRate() throws {
        let clock = ManualClock()
        var pacer = pacer(clock)
        let ticket = try begin(&pacer)
        clock.now += 0.8  // the link took 800 ms to take the frame
        #expect(pacer.begin() == nil)
        pacer.finish(ticket)
        #expect(pacer.begin() != nil)  // the interval has long passed
    }

    @Test func rateNeverExceedsFiveFramesASecond() throws {
        let clock = ManualClock()
        var pacer = pacer(clock)
        var sent = 0
        // 30 camera frames a second for two seconds, each one handed to the link at once.
        for _ in 0..<60 {
            if let ticket = pacer.begin() {
                sent += 1
                pacer.finish(ticket)
            }
            clock.now += 1.0 / 30
        }
        #expect(sent >= 8)
        #expect(sent <= 10)
    }

    @Test func givenUpFrameFreesTheSlotButKeepsTheInterval() throws {
        let clock = ManualClock()
        var pacer = pacer(clock)
        let ticket = try begin(&pacer)
        pacer.finish(ticket)  // could not be encoded, or the link refused it
        #expect(pacer.begin() == nil)
        clock.now += 0.2
        #expect(pacer.begin() != nil)
    }

    @Test func resetForgetsTheFrameInFlightAndIgnoresItsTicket() throws {
        let clock = ManualClock()
        var pacer = pacer(clock)
        let stale = try begin(&pacer)
        pacer.reset()
        #expect(!pacer.isInFlight)
        let current = try begin(&pacer)  // no interval after a reset
        pacer.finish(stale)  // the old frame finishing must not free the new one
        #expect(pacer.isInFlight)
        #expect(pacer.begin() == nil)
        pacer.finish(current)
        #expect(!pacer.isInFlight)
    }

    @Test func customIntervalIsUsed() throws {
        let clock = ManualClock()
        var pacer = PreviewPacer(minimumInterval: 1, clock: { clock.now })
        pacer.finish(try begin(&pacer))
        clock.now += 0.9
        #expect(pacer.begin() == nil)
        clock.now += 0.1
        #expect(pacer.begin() != nil)
        #expect(PreviewPacer.defaultMinimumInterval == 0.2)
    }
}
