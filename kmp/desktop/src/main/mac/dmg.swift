// Packs the finished app into a disk image with our picture behind it: swift dmg.swift Editotsu.app Editotsu.icns dmg.png out.dmg
// Finder reads the window's look from a .DS_Store. That is written here directly, so no window opens and no other program is needed.
import AppKit

let name = "Editotsu"
let size = CGSize(width: 660, height: 380)
let titleBar = 32.0
let iconSize = 128.0
let appAt = CGPoint(x: 170, y: 212)
let folderAt = CGPoint(x: 490, y: 212)

struct Failure: Error, CustomStringConvertible { let description: String }

@discardableResult
func run(_ program: String, _ arguments: String...) throws -> Data {
    let process = Process(), out = Pipe()
    process.executableURL = URL(fileURLWithPath: program)
    process.arguments = arguments
    process.standardOutput = out
    try process.run()
    let said = out.fileHandleForReading.readDataToEndOfFile()
    process.waitUntilExit()
    guard process.terminationStatus == 0 else { throw Failure(description: "\(program) \(arguments.first ?? "") ended with \(process.terminationStatus)") }
    return said
}

// MARK: The picture

/// dmg.png is dmg.svg drawn at twice the window's size. Finder writes the names in black on any picture, so it stays light.
func drawn(_ picture: NSImage, _ scale: Int) -> NSBitmapImageRep {
    let image = NSBitmapImageRep(
        bitmapDataPlanes: nil, pixelsWide: Int(size.width) * scale, pixelsHigh: Int(size.height) * scale, bitsPerSample: 8, samplesPerPixel: 4,
        hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!.retagging(with: .sRGB)!
    image.size = size
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: image)
    NSGraphicsContext.current!.imageInterpolation = .high
    picture.draw(in: CGRect(origin: .zero, size: size))
    return image
}

// MARK: .DS_Store

extension Data {
    mutating func add(_ number: Int) { Swift.withUnsafeBytes(of: UInt32(number).bigEndian) { append(contentsOf: $0) } }
    mutating func add(_ text: String) { append(text.data(using: .ascii)!) }
    func filled(to length: Int) -> Data { precondition(count <= length); return self + Data(count: length - count) }
}

struct Record {
    let file: String, what: String, value: Data

    init(_ file: String, _ what: String, blob: Data) {
        var value = Data()
        value.add("blob"); value.add(blob.count); value.append(blob)
        (self.file, self.what, self.value) = (file, what, value)
    }

    init(_ file: String, _ what: String, plist: [String: Any]) throws {
        self.init(file, what, blob: try PropertyListSerialization.data(fromPropertyList: plist, format: .binary, options: 0))
    }

    init(_ file: String, at place: CGPoint) {
        var blob = Data()
        blob.add(Int(place.x)); blob.add(Int(place.y)); blob.append(contentsOf: [255, 255, 255, 255, 255, 255, 0, 0])
        self.init(file, "Iloc", blob: blob)
    }

    var bytes: Data {
        var all = Data()
        all.add(file.utf16.count)
        all.append(file.data(using: .utf16BigEndian)!)
        all.add(what)
        return all + value
    }
}

/// A tree of one leaf in Finder's blocks: the table of blocks at 2048, what describes the tree at 32, and the leaf at 8192.
func store(_ records: [Record]) -> Data {
    let sorted = records.sorted { ($0.file.lowercased(), $0.what) < ($1.file.lowercased(), $1.what) }
    var leaf = Data()
    leaf.add(0); leaf.add(sorted.count)
    sorted.forEach { leaf.append($0.bytes) }

    var tree = Data()
    [2, 0, sorted.count, 1, 4096].forEach { tree.add($0) }

    var table = Data()
    table.add(3); table.add(0)
    // Each block is where it starts, with the power of two of its length in the lowest bits.
    for block in [2048 | 11, 32 | 5, 8192 | 13] + Array(repeating: 0, count: 253) { table.add(block) }
    table.add(1); table.append(4); table.add("DSDB"); table.add(1)
    for power in 0..<32 {
        let free = [6, 7, 8, 9, 10, 12].contains(power) || (14...30).contains(power)
        table.add(free ? 1 : 0)
        if free { table.add(1 << power) }
    }

    var head = Data()
    head.add("Bud1"); head.add(2048); head.add(2048); head.add(2048)
    var all = Data()
    all.add(1)
    all.append(head.filled(to: 32) + tree.filled(to: 2016) + table.filled(to: 6144) + leaf.filled(to: 8192))
    return all
}

/// Finder finds the picture through an alias. Swift hides the function that makes one, as the system only keeps it for what is old.
func alias(to file: URL) throws -> Data {
    typealias Find = @convention(c) (UnsafePointer<CChar>, UnsafeMutableRawPointer, UnsafeMutableRawPointer?) -> Int32
    typealias Make = @convention(c) (UnsafeRawPointer?, UnsafeRawPointer, UnsafeMutablePointer<UnsafeMutablePointer<UnsafeMutableRawPointer>?>) -> Int16
    typealias Length = @convention(c) (UnsafeRawPointer) -> Int
    func system<T>(_ function: String, _: T.Type) throws -> T {
        guard let found = dlsym(UnsafeMutableRawPointer(bitPattern: -2), function) else { throw Failure(description: "\(function) is gone from this macOS") }
        return unsafeBitCast(found, to: T.self)
    }
    var place = [UInt8](repeating: 0, count: 80)
    var made: UnsafeMutablePointer<UnsafeMutableRawPointer>?
    guard try system("FSPathMakeRef", Find.self)(file.path, &place, nil) == 0, try system("FSNewAlias", Make.self)(nil, place, &made) == 0, let made
    else { throw Failure(description: "No alias for \(file.path)") }
    return Data(bytes: made.pointee, count: try system("GetHandleSize", Length.self)(made))
}

func look(of volume: URL, picture: String) throws -> Data {
    store([
        try Record(".", "bwsp", plist: [
            "WindowBounds": "{{200, 200}, {\(Int(size.width)), \(Int(size.height + titleBar))}}",
            "ShowSidebar": false, "ContainerShowSidebar": false, "ShowToolbar": false, "ShowStatusBar": false, "ShowPathbar": false, "ShowTabView": false,
            "PreviewPaneVisibility": false, "SidebarWidth": 0,
        ]),
        try Record(".", "icvp", plist: [
            "viewOptionsVersion": 1, "backgroundType": 2, "backgroundImageAlias": try alias(to: volume.appendingPathComponent(picture)),
            "backgroundColorRed": 1.0, "backgroundColorGreen": 1.0, "backgroundColorBlue": 1.0,
            "arrangeBy": "none", "gridSpacing": 100.0, "gridOffsetX": 0.0, "gridOffsetY": 0.0, "scrollPositionX": 0.0, "scrollPositionY": 0.0,
            "iconSize": iconSize, "textSize": 13.0, "labelOnBottom": true, "showIconPreview": true, "showItemInfo": false,
        ]),
        Record("\(name).app", at: appAt),
        Record("Applications", at: folderAt),
        // Who has hidden files shown finds them below the window's edge.
        Record(picture, at: CGPoint(x: 170, y: 700)),
        Record(".VolumeIcon.icns", at: CGPoint(x: 490, y: 700)),
    ])
}

// MARK: The image

func pack(app: URL, icon: URL, behind: URL, to result: URL) throws {
    guard let sky = NSImage(contentsOf: behind) else { throw Failure(description: "No picture at \(behind.path)") }
    let files = FileManager.default
    let work = files.temporaryDirectory.appendingPathComponent("editotsu-dmg-\(UUID().uuidString)")
    try files.createDirectory(at: work, withIntermediateDirectories: true)
    defer { try? files.removeItem(at: work) }
    let open = work.appendingPathComponent("open.dmg")
    let bytes = Int(String(decoding: try run("/usr/bin/du", "-sk", app.path), as: UTF8.self).split(separator: "\t")[0])!
    try run("/usr/bin/hdiutil", "create", "-quiet", "-size", "\(bytes * 11 / 10 + 20_000)k", "-fs", "HFS+", "-volname", name, open.path)
    let said = try PropertyListSerialization.propertyList(
        from: run("/usr/bin/hdiutil", "attach", "-nobrowse", "-noautoopen", "-plist", "-mountrandom", work.path, open.path), format: nil) as? [String: Any]
    guard let volume = (said?["system-entities"] as? [[String: Any]])?.compactMap({ $0["mount-point"] as? String }).first.map({ URL(fileURLWithPath: $0) })
    else { throw Failure(description: "The image didn't open") }
    do {
        let picture = ".background.tiff"
        try run("/usr/bin/ditto", app.path, volume.appendingPathComponent("\(name).app").path)
        try files.createSymbolicLink(atPath: volume.appendingPathComponent("Applications").path, withDestinationPath: "/Applications")
        try NSBitmapImageRep.tiffRepresentationOfImageReps(in: [drawn(sky, 1), drawn(sky, 2)], using: .lzw, factor: 0)!.write(to: volume.appendingPathComponent(picture))
        try files.copyItem(at: icon, to: volume.appendingPathComponent(".VolumeIcon.icns"))
        // The bit that says: this has an icon of its own.
        try run("/usr/bin/xattr", "-wx", "com.apple.FinderInfo", String(repeating: "0", count: 16) + "0400" + String(repeating: "0", count: 44), volume.path)
        try look(of: volume, picture: picture).write(to: volume.appendingPathComponent(".DS_Store"))
    } catch {
        _ = try? run("/usr/bin/hdiutil", "detach", "-quiet", "-force", volume.path)
        throw error
    }
    try run("/usr/bin/hdiutil", "detach", "-quiet", volume.path)
    try run("/usr/bin/hdiutil", "convert", "-quiet", "-ov", "-format", "ULMO", "-o", result.path, open.path)
}

let given = CommandLine.arguments.dropFirst().map { URL(fileURLWithPath: $0) }
guard given.count == 4 else { fatalError("Editotsu.app Editotsu.icns dmg.png out.dmg") }
do { try pack(app: given[0], icon: given[1], behind: given[2], to: given[3]) } catch { print(error); exit(1) }
