import CoreBluetooth
import UIKit

/// Role `link-peripheral`, form B (contracts/ble-link.md): advertises the prototype
/// service so the watch can find and connect to the iPhone. Background mode
/// `bluetooth-peripheral` with state restoration (research.md R6).
///
/// In background iOS strips the local name and moves the service UUID to the overflow
/// area, so the first pairing needs the app in foreground (research.md R4).
@MainActor
@Observable
final class PeripheralLink: NSObject, @preconcurrency CBPeripheralManagerDelegate {
    static let restoreID = "dev.crossbeat.probe.peripheral"
    static let service = CBUUID(string: "770A5C81-DF05-4EFE-96F2-D8C42C46197B")
    static let info = CBUUID(string: "2B005D3B-EF8C-4FF7-B357-EC0263CCC5D2")
    static let localName = "CB-Probe-iOS"

    var bluetooth = "desconhecido"
    var advertising = false
    var restored = false
    var infoReads = 0
    var lastError: String?

    private var manager: CBPeripheralManager?
    private var serviceAdded = false

    override init() {
        super.init()
        manager = CBPeripheralManager(
            delegate: self,
            queue: nil,
            options: [CBPeripheralManagerOptionRestoreIdentifierKey: Self.restoreID]
        )
    }

    private var infoValue: Data {
        Data("ios=\(UIDevice.current.systemVersion);app=\(ProbeModel.appVersion);role=link-peripheral".utf8)
    }

    private func publish() {
        guard let manager, manager.state == .poweredOn else { return }
        if !serviceAdded {
            let characteristic = CBMutableCharacteristic(
                type: Self.info, properties: [.read], value: infoValue, permissions: [.readable]
            )
            let service = CBMutableService(type: Self.service, primary: true)
            service.characteristics = [characteristic]
            manager.add(service) // advertising starts in didAdd
        } else if !manager.isAdvertising {
            startAdvertising()
        }
    }

    private func startAdvertising() {
        manager?.startAdvertising([
            CBAdvertisementDataServiceUUIDsKey: [Self.service],
            CBAdvertisementDataLocalNameKey: Self.localName,
        ])
    }

    /// Role switch: stop advertising and drop the service, so nothing keeps the link alive.
    func shutdown() {
        manager?.stopAdvertising()
        manager?.removeAllServices()
        manager?.delegate = nil
        manager = nil
        advertising = false
        bluetooth = "encerrado"
    }

    // MARK: CBPeripheralManagerDelegate (main queue; @preconcurrency checks the isolation at run time)

    func peripheralManagerDidUpdateState(_ peripheral: CBPeripheralManager) {
        bluetooth = Self.describe(peripheral.state)
        if peripheral.state == .poweredOn { publish() } else { advertising = false }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, willRestoreState dict: [String: Any]) {
        restored = true
        let services = dict[CBPeripheralManagerRestoredStateServicesKey] as? [CBMutableService] ?? []
        serviceAdded = services.contains { $0.uuid == Self.service }
        advertising = dict[CBPeripheralManagerRestoredStateAdvertisementDataKey] != nil
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didAdd service: CBService, error: Error?) {
        if let error {
            lastError = "add service: \(error.localizedDescription)"
            return
        }
        serviceAdded = true
        startAdvertising()
    }

    func peripheralManagerDidStartAdvertising(_ peripheral: CBPeripheralManager, error: Error?) {
        advertising = error == nil
        if let error { lastError = "advertising: \(error.localizedDescription)" }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveRead request: CBATTRequest) {
        infoReads += 1
    }

    static func describe(_ state: CBManagerState) -> String {
        switch state {
        case .poweredOn: "ligado"
        case .poweredOff: "desligado"
        case .unauthorized: "sem permissão"
        case .unsupported: "sem suporte"
        case .resetting: "reiniciando"
        default: "desconhecido"
        }
    }
}
