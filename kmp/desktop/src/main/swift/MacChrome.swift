import AppKit
import SwiftUI

// The parts of the window that macOS draws itself: the glass sidebar, the back button and the place of the window
// buttons. Being the system's own glass, it follows the person's glass, contrast and transparency settings.

@available(macOS 26.0, *)
@Observable final class Chrome {
    struct Item: Identifiable { let id: Int32; let label: String; let symbol: String }

    static let shared = Chrome()
    var items: [Item] = []
    var selected: Int32 = 0
    var canGoBack = false
    var query = ""
    var focusSearch = 0
    var tint = Color.accentColor
    weak var window: NSWindow?
    var search: (String) -> Void = { _ in }
    var select: (Int32) -> Void = { _ in }
    var back: () -> Void = {}
}

/// Measured against the App Store of macOS 27: 220 wide, edge to edge, search on top, rows of 38.
@available(macOS 26.0, *)
struct SidebarView: View {
    let chrome = Chrome.shared
    @FocusState private var searching: Bool
    @Namespace private var rows
    @Environment(\.accessibilityReduceMotion) private var calm

    var body: some View {
        VStack(spacing: 0) {
            searchField.padding(.bottom, 16)
            ForEach(chrome.items) { row($0) }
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
                Image(systemName: item.symbol).symbolEffect(.bounce, options: .speed(1.2), value: chosen && !calm).font(.system(size: 17, weight: .light)).foregroundStyle(.tint).frame(width: 22)
                Text(item.label).font(.system(size: 13, weight: chosen ? .bold : .medium))
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 8)
            .frame(height: 38)
            .background {
                // One piece that runs from row to row.
                if chosen {
                    RoundedRectangle(cornerRadius: 10).fill(chrome.tint.opacity(0.16))
                        .matchedGeometryEffect(id: "chosen", in: rows)
                }
            }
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
    onSearch: @escaping @convention(c) (UnsafePointer<CChar>) -> Void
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
            chrome.search = { text in text.withCString { onSearch($0) } }

            // An empty toolbar puts the window buttons where Apple's own sidebar apps have them.
            window.toolbar = NSToolbar(identifier: "main")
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
