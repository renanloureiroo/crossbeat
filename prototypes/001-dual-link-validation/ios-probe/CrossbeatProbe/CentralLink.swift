import CoreBluetooth
import Foundation

/// Role `link-central`, form A (contracts/ble-link.md, research.md R6): finds the watch by
/// the ANCS UUID in its solicited services, connects with "requires ANCS" and system
/// auto-reconnect, and keeps a pending `connect` with no timeout. After the first contact
/// it uses the saved identifier. Background mode `bluetooth-central` with state restoration.
///
/// The app only holds the link; the watch is the one that reads the ANCS.
@MainActor
@Observable
final class CentralLink: NSObject, @preconcurrency CBCentralManagerDelegate {
    static let restoreID = "dev.crossbeat.probe.central"
    static let ancs = CBUUID(string: "7905F431-B5CE-4E99-A40F-4B1E122D00D0")
    private static let watchKey = "watchId"

    var bluetooth = "desconhecido"
    var scanning = false
    var watchName: String?
    var connection = "nenhuma"
    var ancsAuthorized: Bool?
    var restored = false
    var lastEvent = ""

    private var manager: CBCentralManager?
    private var watch: CBPeripheral?

    override init() {
        super.init()
        manager = CBCentralManager(
            delegate: self,
            queue: nil,
            options: [CBCentralManagerOptionRestoreIdentifierKey: Self.restoreID]
        )
    }

    private var savedID: UUID? {
        get { UserDefaults.standard.string(forKey: Self.watchKey).flatMap(UUID.init(uuidString:)) }
        set { UserDefaults.standard.set(newValue?.uuidString, forKey: Self.watchKey) }
    }

    private func start() {
        guard let manager, manager.state == .poweredOn else { return }
        if let watch {
            if watch.state == .disconnected { connect(watch) } else { refresh(watch) }
        } else if let id = savedID, let known = manager.retrievePeripherals(withIdentifiers: [id]).first {
            connect(known)
        } else {
            scan()
        }
    }

    private func scan() {
        guard let manager else { return }
        scanning = true
        // Services nil + solicited UUIDs: the first pairing is done with the app in foreground.
        manager.scanForPeripherals(
            withServices: nil,
            options: [CBCentralManagerScanOptionSolicitedServiceUUIDsKey: [Self.ancs]]
        )
    }

    private func connect(_ peripheral: CBPeripheral) {
        guard let manager else { return }
        watch = peripheral
        watchName = peripheral.name
        manager.connect(peripheral, options: [
            CBConnectPeripheralOptionRequiresANCS: true,
            CBConnectPeripheralOptionEnableAutoReconnect: true,
        ])
        connection = "pedido pendente"
    }

    private func refresh(_ peripheral: CBPeripheral) {
        ancsAuthorized = peripheral.ancsAuthorized
        connection = peripheral.state == .connected ? "conectado" : "pedido pendente"
    }

    /// Forgets the saved watch and cancels the connection, to pair again from scratch.
    func forgetWatch() {
        if let watch { manager?.cancelPeripheralConnection(watch) }
        watch = nil
        savedID = nil
        ancsAuthorized = nil
        connection = "nenhuma"
        start()
    }

    /// Role switch: stop scanning and cancel pending or active connections.
    func shutdown() {
        manager?.stopScan()
        if let watch { manager?.cancelPeripheralConnection(watch) }
        manager?.delegate = nil
        manager = nil
        watch = nil
        scanning = false
        connection = "encerrado"
        bluetooth = "encerrado"
    }

    private func log(_ text: String) {
        lastEvent = "\(Date().formatted(date: .omitted, time: .standard)) \(text)"
    }

    // MARK: CBCentralManagerDelegate (main queue; @preconcurrency checks the isolation at run time)

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        bluetooth = PeripheralLink.describe(central.state)
        if central.state == .poweredOn { start() }
    }

    func centralManager(_ central: CBCentralManager, willRestoreState dict: [String: Any]) {
        restored = true
        if let peripheral = (dict[CBCentralManagerRestoredStatePeripheralsKey] as? [CBPeripheral])?.first {
            watch = peripheral
            watchName = peripheral.name
        }
        log("estado restaurado")
    }

    func centralManager(
        _ central: CBCentralManager,
        didDiscover peripheral: CBPeripheral,
        advertisementData: [String: Any],
        rssi RSSI: NSNumber
    ) {
        let solicited = advertisementData[CBAdvertisementDataSolicitedServiceUUIDsKey] as? [CBUUID] ?? []
        guard solicited.contains(CentralLink.ancs) else { return }
        guard watch == nil else { return }
        central.stopScan()
        scanning = false
        savedID = peripheral.identifier
        log("relógio encontrado")
        connect(peripheral)
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        refresh(peripheral)
        log("conectado")
    }

    func centralManager(_ central: CBCentralManager, didUpdateANCSAuthorizationFor peripheral: CBPeripheral) {
        ancsAuthorized = peripheral.ancsAuthorized
        log("ANCS autorizado: \(peripheral.ancsAuthorized)")
    }

    func centralManager(
        _ central: CBCentralManager,
        didDisconnectPeripheral peripheral: CBPeripheral,
        timestamp: CFAbsoluteTime,
        isReconnecting: Bool,
        error: Error?
    ) {
        log("desconectado (\(error?.localizedDescription ?? "sem erro")); reconexão do sistema: \(isReconnecting)")
        if isReconnecting {
            connection = "reconectando (sistema)"
        } else if peripheral.identifier == watch?.identifier {
            connect(peripheral) // keep a pending connect; requests do not expire
        }
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        log("falha ao conectar: \(error?.localizedDescription ?? "?")")
        if peripheral.identifier == watch?.identifier { connect(peripheral) }
    }
}
