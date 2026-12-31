import AppKit
import SwiftUI

// The parts of the window that macOS draws itself: the glass sidebar, the back button and the place of the window
// buttons. Being the system's own glass, it follows the person's glass, contrast and transparency settings.

@available(macOS 26.0, *)
@Observable final class Chrome {
    struct Item: Identifiable { let id: Int32; let label: String; let symbol: String }

    static let shared = Chrome()
    var items: [Item] = []
    var selected: Int32 = 0 {
        didSet {
            guard selected != oldValue, selected >= 0 else { return }
            lastSelected = selected
            choices[selected, default: 0] += 1
        }
    }
    /// Where the highlight waits while nothing is chosen.
    private(set) var lastSelected: Int32 = 0
    /// How often each row was chosen: only the chosen one's symbol moves, not the one that is left.
    private(set) var choices: [Int32: Int] = [:]
    var canGoBack = false
    var query = ""
    var focusSearch = 0
    var tint = Color.accentColor
    weak var window: NSWindow?
    var search: (String) -> Void = { _ in }
    var select: (Int32) -> Void = { _ in }
    var back: () -> Void = {}
    /// How far a page is swiped away, 0 to 1, and whether it goes for good.
    var swipe: (Double, Bool) -> Void = { _, _ in }
    var pinch: (Double) -> Void = { _ in }
    /// Something under the mouse can still scroll that way itself.
    var holdsSwipe = false
}

/// Measured against the App Store of macOS 27: 220 wide, edge to edge, search on top, rows of 38.
@available(macOS 26.0, *)
struct SidebarView: View {
    let chrome = Chrome.shared
    @FocusState private var searching: Bool
    private let rowHeight: CGFloat = 38
    @Environment(\.accessibilityReduceMotion) private var calm

    var body: some View {
        VStack(spacing: 0) {
            searchField.padding(.bottom, 16)
            VStack(spacing: 0) { ForEach(chrome.items) { row($0) } }
                .background(alignment: .top) {
                    // One piece that runs from row to row.
                    RoundedRectangle(cornerRadius: 10).fill(chrome.tint.opacity(0.16))
                        .frame(height: rowHeight)
                        .offset(y: rowHeight * CGFloat(chrome.lastSelected))
                        .opacity(chrome.selected < 0 ? 0 : 1)
                }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 10)
        .padding(.top, 52)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .glassEffect(.regular, in: .rect(cornerRadius: 18))
        .padding(8)
        .tint(chrome.tint)
        .onChange(of: chrome.focusSearch) { searching = true }
    }

    private var searchField: some View {
        // Only what the person types is told, not what is cleared from here.
        let text = Binding(get: { chrome.query }, set: { new in
            guard new != chrome.query else { return }
            chrome.query = new
            chrome.search(new)
        })
        return HStack(spacing: 5) {
            Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
            TextField("Search", text: text).textFieldStyle(.plain).focused($searching)
                .onExitCommand { text.wrappedValue = ""; searching = false }
            if !chrome.query.isEmpty {
                Button { text.wrappedValue = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary) }
                    .buttonStyle(.plain).accessibilityLabel("Clear")
            }
        }
        .font(.system(size: 13))
        .padding(.horizontal, 9)
        .frame(height: 28)
        .background(.quaternary, in: .capsule)
        .contentShape(.capsule)
        .onTapGesture { searching = true }
    }

    private func row(_ item: Chrome.Item) -> some View {
        let chosen = chrome.selected == item.id
        return Button { chrome.select(item.id) } label: {
            HStack(spacing: 8) {
                Image(systemName: item.symbol).symbolEffect(.bounce, options: .speed(1.2), value: calm ? 0 : chrome.choices[item.id, default: 0]).font(.system(size: 17, weight: .light)).foregroundStyle(.tint).frame(width: 22)
                Text(item.label).font(.system(size: 13, weight: chosen ? .bold : .medium))
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 8)
            .frame(height: rowHeight)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(chosen ? .isSelected : [])
    }
}

@available(macOS 26.0, *)
struct BackView: View {
    let chrome = Chrome.shared

    var body: some View {
        if chrome.canGoBack {
            Button { chrome.back() } label: {
                Image(systemName: "chevron.left").font(.system(size: 15, weight: .semibold)).frame(width: 36, height: 36).contentShape(.circle)
            }
            .buttonStyle(.plain)
            .glassEffect(.regular.interactive(), in: .circle)
            .glassEffectTransition(.materialize)
            .transition(.scale(scale: 0.4).combined(with: .opacity))
            .accessibilityLabel("Back")
        }
    }
}

/// A choice between a few views of the page, in the middle of the window's top bar as in Apple's Calendar.
@available(macOS 26.0, *)
@MainActor final class TopBar: NSObject, NSToolbarDelegate {
    static let shared = TopBar()
    static let choice = NSToolbarItem.Identifier("choice")
    weak var toolbar: NSToolbar?
    var pick: (Int32) -> Void = { _ in }
    private let control = NSSegmentedControl()

    func show(_ labels: [String], selected: Int) {
        guard let toolbar else { return }
        if labels.isEmpty {
            if let index = toolbar.items.firstIndex(where: { $0.itemIdentifier == Self.choice }) { toolbar.removeItem(at: index) }
            return
        }
        if labels != (0..<control.segmentCount).map({ control.label(forSegment: $0) ?? "" }) {
            control.segmentCount = labels.count
            control.trackingMode = .selectOne
            control.segmentDistribution = .fillEqually
            control.controlSize = .large
            control.target = self
            control.action = #selector(picked)
            for (index, label) in labels.enumerated() { control.setLabel(label, forSegment: index) }
            control.sizeToFit()
        }
        control.selectedSegment = selected
        if !toolbar.items.contains(where: { $0.itemIdentifier == Self.choice }) {
            toolbar.insertItem(withItemIdentifier: Self.choice, at: toolbar.items.count)
        }
    }

    @objc private func picked() { pick(Int32(control.selectedSegment)) }

    func toolbar(_ toolbar: NSToolbar, itemForItemIdentifier id: NSToolbarItem.Identifier, willBeInsertedIntoToolbar: Bool) -> NSToolbarItem? {
        guard id == Self.choice else { return nil }
        let item = NSToolbarItem(itemIdentifier: id)
        item.view = control
        item.visibilityPriority = .high
        return item
    }
    func toolbarAllowedItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] { [Self.choice, .flexibleSpace] }
    func toolbarDefaultItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] { [] }
}

/// The menu of a right click, drawn by the system where the mouse is.
@available(macOS 26.0, *)
@MainActor final class ClickMenu: NSObject {
    static let shared = ClickMenu()
    var pick: (Int32) -> Void = { _ in }

    func show(_ items: [String]) {
        let menu = NSMenu()
        for (index, line) in items.enumerated() {
            let parts = line.split(separator: "\t").map(String.init)
            let item = NSMenuItem(title: parts[0], action: #selector(picked), keyEquivalent: "")
            item.target = self
            item.tag = index
            if parts.count > 1 { item.image = NSImage(systemSymbolName: parts[1], accessibilityDescription: nil) }
            menu.addItem(item)
        }
        menu.popUp(positioning: nil, at: NSEvent.mouseLocation, in: nil)
    }

    @objc private func picked(_ item: NSMenuItem) { pick(Int32(item.tag)) }
}

/// `items` holds a line per item: label, tab, symbol name.
@_cdecl("editotsu_chrome_menu")
public func menu(items: UnsafePointer<CChar>) {
    guard #available(macOS 26.0, *) else { return }
    let items = String(cString: items).split(separator: "\n").map(String.init)
    DispatchQueue.main.async { MainActor.assumeIsolated { ClickMenu.shared.show(items) } }
}

/// `labels` holds a line per choice; none takes the control away.
@_cdecl("editotsu_chrome_choice")
public func choice(labels: UnsafePointer<CChar>, selected: Int32) {
    guard #available(macOS 26.0, *) else { return }
    let labels = String(cString: labels).split(separator: "\n").map(String.init)
    DispatchQueue.main.async { MainActor.assumeIsolated { TopBar.shared.show(labels, selected: Int(selected)) } }
}

/// The gestures every Mac app has: two fingers to the right go back while the page follows them, as in Safari, a mouse's
/// back button does too, and a pinch changes the size of what is shown.
@available(macOS 26.0, *)
@MainActor func watchGestures(of window: NSWindow) {
    let chrome = Chrome.shared
    NSEvent.addLocalMonitorForEvents(matching: [.scrollWheel, .swipe, .otherMouseDown, .magnify, .keyDown]) { event in
        guard event.window === window else { return event }
        switch event.type {
        case .keyDown:
            // Java's menu bar has no commands for a text field of the system's own.
            guard event.modifierFlags.intersection(.deviceIndependentFlagsMask) == .command, window.firstResponder is NSText,
                  let action = ["c": #selector(NSText.copy(_:)), "v": #selector(NSText.paste(_:)), "x": #selector(NSText.cut(_:)),
                                "a": #selector(NSText.selectAll(_:))][event.charactersIgnoringModifiers ?? ""] else { return event }
            NSApp.sendAction(action, to: nil, from: nil)
            return nil
        case .magnify:
            chrome.pinch(event.magnification)
            return nil
        case .otherMouseDown where event.buttonNumber == 3 && chrome.canGoBack, .swipe where event.deltaX > 0 && chrome.canGoBack:
            chrome.back()
            return nil
        case .scrollWheel:
            guard event.phase == .began, chrome.canGoBack, !chrome.holdsSwipe, NSEvent.isSwipeTrackingFromScrollEventsEnabled,
                  event.scrollingDeltaX > abs(event.scrollingDeltaY) else { return event }
            var gone = false
            event.trackSwipeEvent(options: [.lockDirection, .clampGestureAmount], dampenAmountThresholdMin: 0, max: 1) { amount, phase, _, _ in
                if gone { return }
                gone = phase == .ended
                chrome.swipe(abs(amount), gone)
            }
            return nil
        default: return event
        }
    }
}

@_cdecl("editotsu_chrome_hold_swipe")
public func holdSwipe(holds: Bool) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { Chrome.shared.holdsSwipe = holds }
}

/// Lets clicks through where nothing is drawn, and doesn't need a first click to wake the window.
@available(macOS 26.0, *)
final class Overlay<Content: View>: NSHostingView<Content> {
    var active: () -> Bool = { true }
    override func hitTest(_ point: NSPoint) -> NSView? { active() ? super.hitTest(point) : nil }
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
    override var mouseDownCanMoveWindow: Bool { false }
}

/// `items` holds a line per item: label, tab, symbol name. False when this macOS has no glass to offer.
@_cdecl("editotsu_chrome_attach")
public func attach(
    title: UnsafePointer<CChar>, items: UnsafePointer<CChar>, sidebarWidth: Double, backX: Double,
    onSelect: @escaping @convention(c) (Int32) -> Void, onBack: @escaping @convention(c) () -> Void,
    onSearch: @escaping @convention(c) (UnsafePointer<CChar>) -> Void, onPick: @escaping @convention(c) (Int32) -> Void,
    onSwipe: @escaping @convention(c) (Double, Bool) -> Void, onPinch: @escaping @convention(c) (Double) -> Void,
    onMenu: @escaping @convention(c) (Int32) -> Void
) -> Bool {
    guard #available(macOS 26.0, *) else { return false }
    let title = String(cString: title)
    let lines = String(cString: items).split(separator: "\n")
    DispatchQueue.main.async {
        MainActor.assumeIsolated {
            guard let window = NSApplication.shared.windows.first(where: { $0.title == title }),
                  let content = window.contentView, let frame = content.superview else { return }
            let chrome = Chrome.shared
            chrome.window = window
            chrome.items = lines.enumerated().map { index, line in
                let parts = line.split(separator: "\t").map(String.init)
                return Chrome.Item(id: Int32(index), label: parts[0], symbol: parts[1])
            }
            chrome.select = { onSelect($0) }
            chrome.back = { onBack() }
            chrome.swipe = { onSwipe($0, $1) }
            chrome.pinch = { onPinch($0) }
            ClickMenu.shared.pick = { onMenu($0) }
            watchGestures(of: window)
            chrome.search = { text in text.withCString { onSearch($0) } }

            // An empty toolbar puts the window buttons where Apple's own sidebar apps have them.
            let toolbar = NSToolbar(identifier: "main")
            toolbar.delegate = TopBar.shared
            toolbar.displayMode = .iconOnly
            toolbar.allowsUserCustomization = false
            toolbar.centeredItemIdentifiers = [TopBar.choice]
            window.toolbar = toolbar
            TopBar.shared.toolbar = toolbar
            TopBar.shared.pick = { onPick($0) }
            window.toolbarStyle = .unified
            window.titlebarSeparatorStyle = .none

            let sidebar = Overlay(rootView: SidebarView())
            sidebar.safeAreaRegions = []
            sidebar.sizingOptions = []
            sidebar.frame = NSRect(x: 0, y: 0, width: sidebarWidth, height: frame.bounds.height)
            sidebar.autoresizingMask = [.height]
            frame.addSubview(sidebar, positioned: .above, relativeTo: content)

            let back = Overlay(rootView: BackView())
            back.safeAreaRegions = []
            back.sizingOptions = []
            back.active = { chrome.canGoBack }
            let y = frame.isFlipped ? 8 : frame.bounds.height - 44
            back.frame = NSRect(x: backX, y: y, width: 36, height: 36)
            back.autoresizingMask = frame.isFlipped ? [.maxYMargin] : [.minYMargin]
            frame.addSubview(back)
        }
    }
    return true
}

@_cdecl("editotsu_chrome_update")
public func update(selected: Int32, canGoBack: Bool) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async {
        withAnimation(.bouncy(duration: 0.4, extraBounce: 0.1)) { Chrome.shared.selected = selected }
        if selected >= 0 { Chrome.shared.query = "" }
        withAnimation(.bouncy(duration: 0.4)) { Chrome.shared.canGoBack = canGoBack }
    }
}

@_cdecl("editotsu_chrome_focus_search")
public func focusSearch() {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { Chrome.shared.focusSearch += 1 }
}

/// The primary colour of the app's theme and the one behind the page, as ARGB.
@_cdecl("editotsu_chrome_tint")
public func tint(argb: Int32, window: Int32) {
    guard #available(macOS 26.0, *) else { return }
    func color(_ argb: Int32) -> NSColor {
        func part(_ shift: UInt32) -> Double { Double(UInt32(bitPattern: argb) >> shift & 0xFF) / 255 }
        return NSColor(srgbRed: part(16), green: part(8), blue: part(0), alpha: 1)
    }
    DispatchQueue.main.async {
        MainActor.assumeIsolated {
            Chrome.shared.tint = Color(nsColor: color(argb))
            Chrome.shared.window?.backgroundColor = color(window)
        }
    }
}

/// The person's "Reduce motion" setting.
@_cdecl("editotsu_less_motion")
public func lessMotion() -> Bool { NSWorkspace.shared.accessibilityDisplayShouldReduceMotion }
