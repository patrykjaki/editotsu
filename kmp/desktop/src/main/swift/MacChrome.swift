import UniformTypeIdentifiers
import AppKit
import MediaPlayer
import Security
import SwiftUI
import UserNotifications

// The parts of the window that macOS draws itself: the glass sidebar, the back button and the place of the window
// buttons. Being the system's own glass, it follows the person's glass, contrast and transparency settings.

@available(macOS 26.0, *)
@Observable final class Chrome {
    struct Item: Identifiable { let id: Int32; let label: String; let symbol: String }

    static let shared = Chrome()
    var items: [Item] = []
    /// The rows were pulled into another order, or one out of the sidebar.
    var arranged: ([Int32]) -> Void = { _ in }
    static let editButton: Int32 = -5
    /// The one that always stays.
    static let home: Int32 = 0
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
    /// What waits in a row, like alerts that weren't seen.
    var counts: [Int32: Int32] = [:]
    var query = ""
    var focusSearch = 0
    /// Null before the app has told; an empty name means nobody is signed in.
    var account: (name: String, picture: URL?)?
    static let accountRow: Int32 = -2
    /// Live Incognito / Rescue / Offline state and inline account tray state.
    var incognito = false
    var rescue = false
    var offline = false
    var trayOpen = false
    var trayIncognitoLabel = "Incognito"
    var trayRescueLabel = "Rescue"
    var trayOfflineLabel = "Offline"
    var trayProfileLabel = "Profile"
    var traySignOutLabel = "Sign out"
    var sidebarWidth: CGFloat = 220
    static let toggleIncognito: Int32 = -6
    static let toggleOffline: Int32 = -7
    static let signOutButton: Int32 = -8
    static let toggleRescue: Int32 = -9
    /// The symbol of the button for the page's side panel; none on a page without one.
    var panel = ""
    var panelLabel = ""
    static let panelButton: Int32 = -3
    static let settingsButton: Int32 = -4
    var tint = Color.accentColor
    weak var window: NSWindow?
    /// How large everything is, 1 for the usual size: in a small window the sidebar shrinks together with the page.
    var size: CGFloat = 1
    /// Everything that lies over the page.
    var overlays: [NSView] = []
    var resizes: NSObjectProtocol?
    var search: (String) -> Void = { _ in }
    var submit: (String) -> Void = { _ in }
    var takeSuggestion: (Int32) -> Void = { _ in }
    /// `fill` is what the field shows once it is taken.
    struct Suggestion: Identifiable { let id: Int; let words: String; let symbol: String; let fill: String; let detail: String }
    var suggestions: [Suggestion] = []
    var marked: Int?
    var searching = false
    var leaveSearch = 0
    var offers: Bool { searching && !suggestions.isEmpty }

    func take(_ index: Int) {
        guard suggestions.indices.contains(index) else { return }
        query = suggestions[index].fill
        leaveSearch += 1
        takeSuggestion(Int32(index))
    }

    /// The keys that belong to the list under the search field. False for all others.
    func handles(_ key: UInt16) -> Bool {
        switch key {
        case 125 where offers: marked = min((marked ?? -1) + 1, suggestions.count - 1)
        case 126 where offers: marked = marked.flatMap { $0 > 0 ? $0 - 1 : nil }
        case 36, 76:
            if offers, let marked { take(marked); break }
            guard !query.isEmpty else { return false }
            leaveSearch += 1
            submit(query)
        default: return false
        }
        return true
    }
    var select: (Int32) -> Void = { _ in }
    var back: () -> Void = {}
    /// How far a page is swiped away, 0 to 1, and whether it goes for good.
    var swipe: (Double, Bool) -> Void = { _, _ in }
    var pinch: (Double) -> Void = { _ in }
    /// Something under the mouse can still scroll that way itself.
    var holdsSwipe = false
    /// Whether what is under the mouse stops at a picture. It is told when the fingers touch and when they let go and how
    /// fast, in points a second to the right, and moves on by itself instead of with the system's momentum.
    var snaps = false
    var firmPress: () -> Void = {}
    var pull: (Int32, Double, Double, Double, Double) -> Void = { _, _, _, _, _ in }
    var fingers: (Bool, Double) -> Void = { _, _ in }
}

/// Measured against the App Store of macOS 27: 220 wide, edge to edge, search on top, rows of 38.
@available(macOS 26.0, *)
struct SidebarView: View {
    let chrome = Chrome.shared
    @FocusState private var searching: Bool
    @State private var gear = 0
    /// The row that is pulled, where it was, and how far it is from its place now.
    @State private var held: Int32?
    @State private var from = 0
    @State private var pull = CGSize.zero
    @State private var refuses: Int32?
    @State private var shake: CGFloat = 0
    private var size: CGFloat { chrome.size }
    private var rowHeight: CGFloat { 38 * size }
    @Environment(\.accessibilityReduceMotion) private var calm

    var body: some View {
        VStack(spacing: 0) {
            searchField.padding(.bottom, 12 * size)
            ScrollView(.vertical, showsIndicators: false) {
                VStack(spacing: 0) { ForEach(chrome.items) { pulled($0) } }
                    .background(alignment: .top) {
                        // One piece that runs from row to row.
                        RoundedRectangle(cornerRadius: 10 * size).fill(chrome.tint.opacity(0.16))
                            .frame(height: rowHeight)
                            .offset(x: held == chrome.lastSelected ? pull.width : 0, y: rowHeight * CGFloat(place ?? 0) + (held == chrome.lastSelected ? pull.height : 0))
                            .opacity(chrome.selected < 0 || place == nil ? 0 : 1)
                    }
            }
            .frame(maxHeight: .infinity)
            if let account = chrome.account {
                if chrome.trayOpen && !account.name.isEmpty {
                    accountTray
                        .padding(.top, 6 * size)
                        .padding(.bottom, 6 * size)
                        .transition(calm ? .opacity : .move(edge: .bottom).combined(with: .opacity))
                }
                HStack(spacing: 2) {
                    accountRow(account.name, account.picture)
                    Button {
                        withAnimation(calm ? nil : Self.room) { chrome.trayOpen = false }
                        gear += 1
                        chrome.select(Chrome.settingsButton)
                    } label: {
                        MovingIcon(name: "gear", chosen: false, turn: calm ? 0 : gear).tint(.secondary)
                            .frame(width: 20 * size).frame(width: 36 * size, height: 44 * size).contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    .help("Settings")
                    .accessibilityLabel("Settings")
                }
            }
        }
        .padding(.horizontal, 10 * size)
        // Below the window's buttons, which stay as large as they are.
        .padding(.top, 52)
        .padding(.bottom, 10 * size)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .glassEffect(.regular, in: .rect(cornerRadius: 18))
        .padding(8 * size)
        .tint(chrome.tint)
        .onChange(of: chrome.focusSearch) { searching = true }
        .onChange(of: chrome.leaveSearch) { searching = false }
        .onChange(of: searching) {
            chrome.searching = searching
            chrome.marked = nil
            // Offers what fits the field as it is, which for an empty one is the latest searches.
            if searching && chrome.selected >= 0 { chrome.search(chrome.query) }
        }
    }

    /// Where the chosen page is in the sidebar; nowhere once it was taken out.
    private var place: Int? { chrome.items.firstIndex { $0.id == chrome.lastSelected } }

    /// A row that can be pulled to another place, as in Finder, or out of the sidebar. The others make room for it.
    private func pulled(_ item: Chrome.Item) -> some View {
        let own = held == item.id
        return row(item)
            .background(.primary.opacity(own && chrome.selected != item.id ? 0.08 : 0), in: .rect(cornerRadius: 10 * size))
            .offset(own ? pull : .zero)
            .offset(x: refuses == item.id ? shake : 0)
            .opacity(own && leaves ? 0.45 : 1)
            .zIndex(own ? 1 : 0)
            .highPriorityGesture(DragGesture(minimumDistance: 6, coordinateSpace: .global).onChanged { drag(item, $0.translation) }.onEnded { _ in letGo(item) })
            .contextMenu {
                if item.id != Chrome.home { Button("Remove from Sidebar", systemImage: "minus.circle") { remove(item) } }
                Button("Edit Sidebar…", systemImage: "slider.horizontal.3") { chrome.select(Chrome.editButton) }
            }
    }

    private var leaves: Bool { abs(pull.width) > 110 * size }
    private static let room = Animation.spring(response: 0.29, dampingFraction: 0.86)

    private func drag(_ item: Chrome.Item, _ way: CGSize) {
        guard let now = chrome.items.firstIndex(where: { $0.id == item.id }) else { return }
        if held != item.id { held = item.id; from = now }
        let to = min(max(from + Int((way.height / rowHeight).rounded()), 0), chrome.items.count - 1)
        if to != now {
            withAnimation(calm ? nil : Self.room) { chrome.items.insert(chrome.items.remove(at: now), at: to) }
        }
        // It stays under the mouse although its place has changed.
        var still = Transaction(); still.disablesAnimations = true
        withTransaction(still) { pull = CGSize(width: way.width, height: way.height - CGFloat(to - from) * rowHeight) }
    }

    private func letGo(_ item: Chrome.Item) {
        let out = leaves
        withAnimation(calm ? nil : Self.room) { pull = .zero; held = nil }
        if out && item.id != Chrome.home { return remove(item) }
        if out && !calm {
            refuses = item.id
            shake = 14
            withAnimation(calm ? nil : .spring(response: 0.22, dampingFraction: 0.3)) { shake = 0 }
        }
        chrome.arranged(chrome.items.map(\.id))
    }

    private func remove(_ item: Chrome.Item) {
        withAnimation(calm ? nil : Self.room) { chrome.items.removeAll { $0.id == item.id } }
        chrome.arranged(chrome.items.map(\.id))
    }

    private var searchField: some View {
        // Only what the person types is told, not what is cleared from here.
        let text = Binding(get: { chrome.query }, set: { new in
            guard new != chrome.query else { return }
            chrome.query = new
            chrome.marked = nil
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
        .font(.system(size: 13 * size))
        .padding(.horizontal, 9 * size)
        .frame(height: 28 * size)
        .background(.quaternary, in: .capsule)
        .overlay { Capsule().inset(by: -1.5).stroke(chrome.tint.opacity(0.7), lineWidth: 3).opacity(searching ? 1 : 0) }
        .animation(calm ? nil : .snappy(duration: 0.18), value: searching)
        .contentShape(.capsule)
        .onTapGesture { searching = true }
    }

    /// Inline tray above the account row inside the sidebar glass.
    private var accountTray: some View {
        VStack(spacing: 8 * size) {
            HStack(spacing: 4 * size) {
                trayTile(symbol: "eyeglasses", label: chrome.trayIncognitoLabel, active: chrome.incognito) {
                    chrome.select(Chrome.toggleIncognito)
                }
                trayTile(symbol: "lifepreserver", label: chrome.trayRescueLabel, active: chrome.rescue) {
                    chrome.select(Chrome.toggleRescue)
                }
                trayTile(symbol: "icloud.slash", label: chrome.trayOfflineLabel, active: chrome.offline) {
                    chrome.select(Chrome.toggleOffline)
                }
            }
            Divider().opacity(0.45)
            VStack(spacing: 2 * size) {
                trayRow(symbol: "person.crop.circle", label: chrome.trayProfileLabel) {
                    withAnimation(calm ? nil : Self.room) { chrome.trayOpen = false }
                    chrome.select(Chrome.accountRow)
                }
                trayRow(symbol: "rectangle.portrait.and.arrow.right", label: chrome.traySignOutLabel) {
                    withAnimation(calm ? nil : Self.room) { chrome.trayOpen = false }
                    chrome.select(Chrome.signOutButton)
                }
            }
        }
        .padding(8 * size)
        .background(.primary.opacity(0.06), in: .rect(cornerRadius: 14 * size))
        .overlay { RoundedRectangle(cornerRadius: 14 * size).stroke(.primary.opacity(0.10), lineWidth: 0.5) }
    }

    private func trayTile(symbol: String, label: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 3 * size) {
                Image(systemName: symbol).font(.system(size: 15 * size, weight: .medium))
                Text(label).font(.system(size: 10 * size, weight: .medium)).lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 54 * size)
            .foregroundStyle(active ? chrome.tint : .secondary)
            .background(active ? chrome.tint.opacity(0.18) : .primary.opacity(0.07), in: .rect(cornerRadius: (active ? 14 : 20) * size))
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(active ? .isSelected : [])
        .animation(calm ? nil : Self.room, value: active)
    }

    private func trayRow(symbol: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 8 * size) {
                Image(systemName: symbol).font(.system(size: 14 * size)).foregroundStyle(.secondary).frame(width: 18 * size)
                Text(label).font(.system(size: 13 * size)).lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 8 * size)
            .frame(height: 32 * size)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }

    /// Who is signed in, at the bottom as in the App Store. Pressed, toggles the inline account tray (or signs in).
    private func accountRow(_ name: String, _ picture: URL?) -> some View {
        Button {
            if name.isEmpty {
                chrome.select(Chrome.accountRow)
            } else {
                withAnimation(calm ? nil : Self.room) { chrome.trayOpen.toggle() }
            }
        } label: {
            HStack(spacing: 9 * size) {
                ZStack(alignment: .bottomTrailing) {
                    if let picture {
                        AsyncImage(url: picture) { $0.resizable().scaledToFill() } placeholder: {
                            Image(systemName: "person.crop.circle.fill").resizable().foregroundStyle(.secondary)
                        }
                        .id(picture)
                        .frame(width: 28 * size, height: 28 * size)
                        .clipShape(.circle)
                        .overlay {
                            Circle().stroke(chrome.incognito ? chrome.tint : .secondary.opacity(0.25), lineWidth: chrome.incognito ? 1.5 : 1)
                        }
                        if chrome.incognito {
                            Image(systemName: "eyeglasses")
                                .font(.system(size: 7 * size, weight: .bold))
                                .foregroundStyle(.white)
                                .frame(width: 13 * size, height: 13 * size)
                                .background(chrome.tint, in: .circle)
                                .offset(x: 2 * size, y: 2 * size)
                        }
                    } else {
                        Image(systemName: chrome.incognito ? "eyeglasses" : "person.crop.circle.fill")
                            .resizable()
                            .scaledToFit()
                            .foregroundStyle(chrome.incognito ? chrome.tint : .secondary)
                            .frame(width: 24 * size, height: 24 * size)
                    }
                }
                Text(name.isEmpty ? "Sign In" : name).font(.system(size: 13 * size, weight: .medium)).lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 8 * size)
            .frame(height: 44 * size)
            .background(chrome.tint.opacity((chrome.selected == Chrome.accountRow || chrome.trayOpen) ? 0.16 : 0), in: .rect(cornerRadius: 10 * size))
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(chrome.trayOpen ? .isSelected : [])
    }

    private func row(_ item: Chrome.Item) -> some View {
        let chosen = chrome.selected == item.id
        return Button {
            // At once: the page itself may take a moment.
            withAnimation(calm ? nil : .smooth(duration: 0.32)) {
                chrome.selected = item.id
                chrome.trayOpen = false
            }
            chrome.select(item.id)
        } label: {
            HStack(spacing: 8 * size) {
                MovingIcon(name: item.symbol, chosen: chosen, turn: calm ? 0 : chrome.choices[item.id, default: 0]).frame(width: 22 * size)
                Text(item.label).font(.system(size: 13 * size, weight: chosen ? .bold : .medium)).transaction { $0.animation = nil }
                Spacer(minLength: 0)
                if let count = chrome.counts[item.id], count > 0 {
                    Text("\(count)").font(.system(size: 13 * size)).foregroundStyle(.secondary).monospacedDigit()
                }
            }
            .padding(.horizontal, 8 * size)
            .frame(height: rowHeight)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(chosen ? .isSelected : [])
    }
}

/// What the search field offers. Measured against the App Store: rows of 24, right under the field, and as wide as the longest
/// name needs, so that two seasons of one show can be told apart.
@available(macOS 26.0, *)
struct SuggestionsView: View {
    @Environment(\.accessibilityReduceMotion) private var calm
    static let narrowest: CGFloat = 255, widest: CGFloat = 480, rowHeight: CGFloat = 24, edge: CGFloat = 5, room: CGFloat = 24
    let chrome = Chrome.shared

    @MainActor static var width: CGFloat {
        let font = NSFont.systemFont(ofSize: 13)
        func long(_ words: String) -> CGFloat { (words as NSString).size(withAttributes: [.font: font]).width.rounded(.up) }
        // The symbol, the gaps and both edges on top of the words.
        let needed = Chrome.shared.suggestions.map { long($0.words) + ($0.detail.isEmpty ? 0 : long($0.detail) + 18) + 58 }.max() ?? 0
        return min(max(needed, narrowest), widest) * Chrome.shared.size
    }

    var body: some View {
        VStack(spacing: 0) {
            if chrome.offers {
                VStack(spacing: 0) { ForEach(chrome.suggestions) { row($0) } }
                    .padding(Self.edge * chrome.size)
                    .frame(width: Self.width)
                    // Nearly solid: the rows of the sidebar lie right under it.
                    .glassEffect(.regular.tint(Color(nsColor: .windowBackgroundColor).opacity(0.6)), in: .rect(cornerRadius: 12))
                    .transition(.scale(scale: 0.94, anchor: .top).combined(with: .opacity))
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .padding(Self.room)
        .tint(chrome.tint)
        .animation(calm ? nil : .snappy(duration: 0.18), value: chrome.offers)
    }

    private func row(_ item: Chrome.Suggestion) -> some View {
        let marked = chrome.marked == item.id
        return Button { chrome.take(item.id) } label: {
            HStack(spacing: 7 * chrome.size) {
                Image(systemName: item.symbol).font(.system(size: 12 * chrome.size)).foregroundStyle(.secondary).frame(width: 16 * chrome.size)
                Text(item.words).font(.system(size: 13 * chrome.size)).lineLimit(1).truncationMode(.middle)
                Spacer(minLength: 0)
                if !item.detail.isEmpty { Text(item.detail).font(.system(size: 13 * chrome.size)).foregroundStyle(.secondary).fixedSize() }
            }
            .padding(.horizontal, 10 * chrome.size)
            .frame(height: Self.rowHeight * chrome.size)
            .background(marked ? AnyShapeStyle(chrome.tint.opacity(0.3)) : AnyShapeStyle(.clear), in: .rect(cornerRadius: 7))
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .onHover { if $0 { chrome.marked = item.id } }
    }
}

@_cdecl("editotsu_chrome_count")
public func count(row: Int32, number: Int32) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { Chrome.shared.counts[row] = number }
}

/// `items` holds a line per suggestion: words, tab, symbol, tab, what the field shows once it is taken.
@_cdecl("editotsu_chrome_suggest")
public func suggest(items: UnsafePointer<CChar>) {
    guard #available(macOS 26.0, *) else { return }
    let lines = String(cString: items).split(separator: "\n")
    DispatchQueue.main.async {
        Chrome.shared.suggestions = lines.enumerated().map { index, line in
            let parts = line.split(separator: "\t", omittingEmptySubsequences: false).map(String.init)
            return Chrome.Suggestion(id: index, words: parts[0], symbol: parts[1], fill: parts[2], detail: parts[3])
        }
        if let marked = Chrome.shared.marked, marked >= lines.count { Chrome.shared.marked = nil }
    }
}

@available(macOS 26.0, *)
struct BackView: View {
    let chrome = Chrome.shared

    var body: some View {
        if chrome.canGoBack {
            Button { chrome.back() } label: {
                Image(systemName: "chevron.left").font(.system(size: 15 * chrome.size, weight: .semibold)).frame(width: 36 * chrome.size, height: 36 * chrome.size).contentShape(.circle)
            }
            .buttonStyle(.plain)
            .modifier(RoundGlass())
            .glassEffectTransition(.materialize)
            .transition(.scale(scale: 0.4).combined(with: .opacity))
            .accessibilityLabel("Back")
        }
    }
}

@available(macOS 26.0, *)
struct PanelButton: View {
    let chrome = Chrome.shared

    var body: some View {
        if !chrome.panel.isEmpty {
            Button { chrome.select(Chrome.panelButton) } label: {
                Image(systemName: chrome.panel).font(.system(size: 15 * chrome.size, weight: .medium)).contentTransition(.symbolEffect(.replace)).frame(width: 36 * chrome.size, height: 36 * chrome.size).contentShape(.circle)
            }
            .buttonStyle(.plain)
            .modifier(RoundGlass())
            .glassEffectTransition(.materialize)
            .transition(.scale(scale: 0.4).combined(with: .opacity))
            .help(chrome.panelLabel)
            .accessibilityLabel(chrome.panelLabel)
        }
    }
}

@_cdecl("editotsu_chrome_panel")
public func panel(symbol: UnsafePointer<CChar>, label: UnsafePointer<CChar>) {
    guard #available(macOS 26.0, *) else { return }
    let symbol = String(cString: symbol), label = String(cString: label)
    DispatchQueue.main.async { withAnimation(NSWorkspace.shared.accessibilityDisplayShouldReduceMotion ? nil : .bouncy(duration: 0.4)) { Chrome.shared.panel = symbol }; if !label.isEmpty { Chrome.shared.panelLabel = label } }
}

/// A choice between a few views of the page, in the middle of the window's top bar as in Apple's Calendar.
@available(macOS 26.0, *)
@MainActor final class TopBar: NSObject, NSToolbarDelegate {
    static let shared = TopBar()
    static let choice = NSToolbarItem.Identifier("choice")
    /// Keeps the width of the sidebar free, so that the choice is in the middle of the page and not of the window.
    static let sidebar = NSToolbarItem.Identifier("sidebar")
    weak var toolbar: NSToolbar?
    var pick: (Int32) -> Void = { _ in }
    private var control = NSSegmentedControl()
    var spacer: NSLayoutConstraint?
    var sidebarSpace: CGFloat { max(0, Chrome.shared.sidebarWidth * Chrome.shared.size - 100) }

    func show(_ labels: [String], selected: Int) {
        guard let toolbar else { return }
        func clear() { while !toolbar.items.isEmpty { toolbar.removeItem(at: toolbar.items.count - 1) } }
        if labels.isEmpty { return clear() }
        if labels != (0..<control.segmentCount).map({ control.label(forSegment: $0) ?? "" }) {
            // A new one: the bar keeps the width and the glass of a control that is already in it.
            clear()
            control = NSSegmentedControl()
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
            for id in [Self.sidebar, .flexibleSpace, Self.choice, .flexibleSpace] { toolbar.insertItem(withItemIdentifier: id, at: toolbar.items.count) }
        }
    }

    @objc private func picked() { pick(Int32(control.selectedSegment)) }

    func toolbar(_ toolbar: NSToolbar, itemForItemIdentifier id: NSToolbarItem.Identifier, willBeInsertedIntoToolbar: Bool) -> NSToolbarItem? {
        if id == Self.sidebar {
            let item = NSToolbarItem(itemIdentifier: id)
            let room = NSView()
            spacer = room.widthAnchor.constraint(equalToConstant: sidebarSpace)
            spacer?.isActive = true
            room.heightAnchor.constraint(equalToConstant: 1).isActive = true
            item.view = room
            item.isBordered = false
            return item
        }
        guard id == Self.choice else { return nil }
        let item = NSToolbarItem(itemIdentifier: id)
        item.view = control
        item.visibilityPriority = .high
        return item
    }
    func toolbarAllowedItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] { [Self.sidebar, Self.choice, .flexibleSpace] }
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

/// Two fingers on the trackpad, from touching it to letting go.
@available(macOS 26.0, *)
@MainActor final class Stroke {
    private var watched = false, coasts = false
    private var way = CGSize.zero
    private var moves: [(at: TimeInterval, by: Double)] = []

    /// True for momentum that is not wanted, as what was let go is on its way to a picture already.
    func follow(_ event: NSEvent, _ chrome: Chrome) -> Bool {
        if !event.momentumPhase.isEmpty { return coasts }
        switch event.phase {
        case .began:
            (watched, coasts, way, moves) = (chrome.snaps, false, .zero, [])
            if watched { chrome.fingers(true, 0) }
        case .ended, .cancelled:
            guard watched else { break }
            watched = false
            coasts = abs(way.width) > abs(way.height)
            // Resting before letting go is no push.
            let last = moves.filter { event.timestamp - $0.at < 0.08 }
            let time = max(event.timestamp - (last.first?.at ?? event.timestamp), 0.016)
            chrome.fingers(false, coasts ? last.dropFirst().reduce(0) { $0 + $1.by } / time : 0)
            return false
        default: break
        }
        way.width += event.scrollingDeltaX
        way.height += event.scrollingDeltaY
        moves.append((event.timestamp, event.scrollingDeltaX))
        return false
    }
}

/// The gestures every Mac app has: two fingers to the right go back while the page follows them, as in Safari, a mouse's
/// back button does too, and a pinch changes the size of what is shown.
@available(macOS 26.0, *)
@MainActor func watchGestures(of window: NSWindow) {
    let chrome = Chrome.shared, stroke = Stroke()
    var pressedFirmly = false
    NSEvent.addLocalMonitorForEvents(matching: [.pressure, .scrollWheel, .swipe, .otherMouseDown, .magnify, .keyDown, .leftMouseDown]) { event in
        guard event.window === window else { return event }
        switch event.type {
        case .pressure:
            // Stage two is the system Force Click, with its own tactile feedback.
            if event.stage == 2 && !pressedFirmly {
                pressedFirmly = true
                chrome.firmPress()
            }
            return event
        case .leftMouseDown:
            pressedFirmly = false
            if chrome.trayOpen && event.locationInWindow.x > chrome.sidebarWidth * chrome.size {
                withAnimation(NSWorkspace.shared.accessibilityDisplayShouldReduceMotion ? nil : .spring(response: 0.29, dampingFraction: 0.86)) {
                    chrome.trayOpen = false
                }
            }
            return event
        case .keyDown:
            if event.keyCode == 53 && chrome.trayOpen {
                withAnimation(NSWorkspace.shared.accessibilityDisplayShouldReduceMotion ? nil : .spring(response: 0.29, dampingFraction: 0.86)) {
                    chrome.trayOpen = false
                }
                return nil
            }
            // Not while an input method is still putting a word together.
            if let field = window.firstResponder as? NSTextView, !field.hasMarkedText(), chrome.searching,
               event.modifierFlags.isDisjoint(with: [.command, .option, .control]), chrome.handles(event.keyCode) { return nil }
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
            if event.momentumPhase.isEmpty, let phase = [NSEvent.Phase.began, .changed, .ended, .cancelled].firstIndex(of: event.phase) {
                let at = event.locationInWindow
                chrome.pull(Int32(phase), at.x, window.frame.height - at.y, event.scrollingDeltaX, event.scrollingDeltaY)
            }
            if stroke.follow(event, chrome) { return nil }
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

@_cdecl("editotsu_chrome_snaps")
public func snaps(on: Bool) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { Chrome.shared.snaps = on }
}

@_cdecl("editotsu_chrome_pressure")
public func pressure(told: @escaping @convention(c) () -> Void) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { Chrome.shared.firmPress = told }
}

@_cdecl("editotsu_chrome_pull")
public func pull(told: @escaping @convention(c) (Int32, Double, Double, Double, Double) -> Void) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { Chrome.shared.pull = told }
}

@_cdecl("editotsu_chrome_fingers")
public func fingers(told: @escaping @convention(c) (Bool, Double) -> Void) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { Chrome.shared.fingers = told }
}

/// A round button over any picture. In dark themes its icon is white, which a bright picture behind the glass would swallow,
/// so the glass is dimmed a bit there.
@available(macOS 26.0, *)
struct RoundGlass: ViewModifier {
    @Environment(\.colorScheme) private var scheme
    func body(content: Content) -> some View {
        content.glassEffect((scheme == .dark ? .regular.tint(.black.opacity(0.35)) : Glass.regular).interactive(), in: .circle)
    }
}

/// Lets clicks through where nothing is drawn, and doesn't need a first click to wake the window.
@available(macOS 26.0, *)
final class Overlay<Content: View>: NSHostingView<Content> {
    var active: () -> Bool = { true }
    /// The part of it, inside its margin and from the top left, that takes clicks. Null for all of it.
    var area: (() -> CGSize)?
    override func hitTest(_ point: NSPoint) -> NSView? {
        guard active() else { return nil }
        if let size = area?() {
            let inside = convert(point, from: superview), room = SuggestionsView.room
            let y = isFlipped ? inside.y : bounds.height - inside.y
            guard CGRect(origin: CGPoint(x: room, y: room), size: size).contains(CGPoint(x: inside.x, y: y)) else { return nil }
        }
        return super.hitTest(point)
    }
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
    override var mouseDownCanMoveWindow: Bool { false }
}

/// The system's switches on a page. They lie over what the app draws and under the sidebar.
@available(macOS 26.0, *)
@MainActor final class Switches {
    @Observable final class Model { var on = false }

    struct SwitchView: View {
        let model: Model
        let told: (Bool) -> Void
        var body: some View {
            Toggle("", isOn: Binding(get: { model.on }, set: { model.on = $0; told($0) }))
                .labelsHidden().toggleStyle(.switch).tint(Chrome.shared.tint)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                // The drawn one under it is what VoiceOver reads.
                .accessibilityHidden(true)
        }
    }

    /// A page can still be scrolled with the mouse on a switch.
    final class Host: NSHostingView<SwitchView> {
        weak var page: NSView?
        override func scrollWheel(with event: NSEvent) { page?.scrollWheel(with: event) }
        override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
        override var mouseDownCanMoveWindow: Bool { false }
    }

    static let shared = Switches()
    /// Room around a switch: it grows while it is held.
    static let size = CGSize(width: 74, height: 44)
    weak var content: NSView?
    var told: (Int32, Bool) -> Void = { _, _ in }
    private var shown: [Int32: (model: Model, view: Host)] = [:]

    func put(_ id: Int32, x: Double, y: Double, on: Bool) {
        guard let content, let frame = content.superview else { return }
        take(id)
        let model = Model()
        model.on = on
        let view = Host(rootView: SwitchView(model: model) { [weak self] in self?.told(id, $0) })
        view.page = content
        view.safeAreaRegions = []
        view.sizingOptions = []
        let top = y - Self.size.height / 2
        view.frame = NSRect(x: content.frame.minX + x - Self.size.width / 2,
                            y: frame.isFlipped ? content.frame.minY + top : content.frame.maxY - top - Self.size.height,
                            width: Self.size.width, height: Self.size.height)
        frame.addSubview(view, positioned: .above, relativeTo: content)
        shown[id] = (model, view)
    }

    func turn(_ id: Int32, on: Bool) { if let model = shown[id]?.model, model.on != on { model.on = on } }
    func take(_ id: Int32) { shown.removeValue(forKey: id)?.view.removeFromSuperview() }
}

@_cdecl("editotsu_chrome_toggles")
public func toggles(told: @escaping @convention(c) (Int32, Bool) -> Void) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { MainActor.assumeIsolated { Switches.shared.told = { told($0, $1) } } }
}

@_cdecl("editotsu_chrome_toggle")
public func toggle(id: Int32, x: Double, y: Double, on: Bool) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { MainActor.assumeIsolated { Switches.shared.put(id, x: x, y: y, on: on) } }
}

@_cdecl("editotsu_chrome_toggle_turn")
public func toggleTurn(id: Int32, on: Bool) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { MainActor.assumeIsolated { Switches.shared.turn(id, on: on) } }
}

@_cdecl("editotsu_chrome_toggle_take")
public func toggleTake(id: Int32) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { MainActor.assumeIsolated { Switches.shared.take(id) } }
}

@available(macOS 26.0, *)
private func pages(_ lines: String) -> [Chrome.Item] {
    lines.split(separator: "\n").compactMap { line in
        let parts = line.split(separator: "\t").map(String.init)
        guard parts.count == 3, let id = Int32(parts[0]) else { return nil }
        return Chrome.Item(id: id, label: parts[1], symbol: parts[2])
    }
}

/// What the sidebar lists, as in `editotsu_chrome_attach`.
@_cdecl("editotsu_chrome_items")
public func items(items: UnsafePointer<CChar>) {
    guard #available(macOS 26.0, *) else { return }
    let new = pages(String(cString: items))
    DispatchQueue.main.async {
        guard Chrome.shared.items.map(\.id) != new.map(\.id) else { return }
        withAnimation(NSWorkspace.shared.accessibilityDisplayShouldReduceMotion ? nil : .spring(response: 0.29, dampingFraction: 0.86)) { Chrome.shared.items = new }
    }
}

/// Hears the numbers of the rows, with commas between them, each time they were arranged.
@_cdecl("editotsu_chrome_arranged")
public func arranged(told: @escaping @convention(c) (UnsafePointer<CChar>) -> Void) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { Chrome.shared.arranged = { ids in ids.map(String.init).joined(separator: ",").withCString { told($0) } } }
}

/// `items` holds a line per item: its number, tab, label, tab, symbol name. False when this macOS has no glass to offer.
@_cdecl("editotsu_chrome_attach")
public func attach(
    title: UnsafePointer<CChar>, items: UnsafePointer<CChar>, sidebarWidth: Double, backX: Double, usualWidth: Double, usualHeight: Double, leastSize: Double,
    onSelect: @escaping @convention(c) (Int32) -> Void, onBack: @escaping @convention(c) () -> Void,
    onSearch: @escaping @convention(c) (UnsafePointer<CChar>) -> Void, onPick: @escaping @convention(c) (Int32) -> Void,
    onSwipe: @escaping @convention(c) (Double, Bool) -> Void, onPinch: @escaping @convention(c) (Double) -> Void,
    onMenu: @escaping @convention(c) (Int32) -> Void,
    onSubmit: @escaping @convention(c) (UnsafePointer<CChar>) -> Void, onSuggested: @escaping @convention(c) (Int32) -> Void
) -> Bool {
    guard #available(macOS 26.0, *) else { return false }
    let title = String(cString: title)
    let pages = pages(String(cString: items))
    DispatchQueue.main.async {
        MainActor.assumeIsolated {
            guard let window = NSApplication.shared.windows.first(where: { $0.title == title }),
                  let content = window.contentView, let frame = content.superview else { return }
            let chrome = Chrome.shared
            chrome.window = window
            chrome.items = pages
            chrome.select = { onSelect($0) }
            chrome.back = { onBack() }
            chrome.swipe = { onSwipe($0, $1) }
            chrome.pinch = { onPinch($0) }
            ClickMenu.shared.pick = { onMenu($0) }
            watchGestures(of: window)
            chrome.search = { text in text.withCString { onSearch($0) } }
            chrome.submit = { text in text.withCString { onSubmit($0) } }
            chrome.takeSuggestion = { onSuggested($0) }

            // An empty toolbar puts the window buttons where Apple's own sidebar apps have them.
            let toolbar = NSToolbar(identifier: "main")
            toolbar.delegate = TopBar.shared
            toolbar.displayMode = .iconOnly
            toolbar.allowsUserCustomization = false
            window.toolbar = toolbar
            TopBar.shared.toolbar = toolbar
            TopBar.shared.pick = { onPick($0) }
            window.toolbarStyle = .unified
            window.titlebarSeparatorStyle = .none

            let sidebar = Overlay(rootView: SidebarView())
            sidebar.safeAreaRegions = []
            sidebar.sizingOptions = []
            frame.addSubview(sidebar, positioned: .above, relativeTo: content)
            Switches.shared.content = content

            let suggestions = Overlay(rootView: SuggestionsView())
            suggestions.safeAreaRegions = []
            suggestions.sizingOptions = []
            suggestions.area = {
                guard chrome.offers else { return .zero }
                return CGSize(width: SuggestionsView.width, height: (CGFloat(chrome.suggestions.count) * SuggestionsView.rowHeight + 2 * SuggestionsView.edge) * chrome.size)
            }
            // Right under the search field, with room for the glass's shadow around it.
            let room = SuggestionsView.room, tall = SuggestionsView.rowHeight * 8 + 2 * SuggestionsView.edge + 2 * room, wide = SuggestionsView.widest + 2 * room
            frame.addSubview(suggestions, positioned: .above, relativeTo: sidebar)

            let back = Overlay(rootView: BackView())
            back.safeAreaRegions = []
            back.sizingOptions = []
            back.active = { chrome.canGoBack }
            frame.addSubview(back)

            let panel = Overlay(rootView: PanelButton())
            panel.safeAreaRegions = []
            panel.sizingOptions = []
            panel.active = { !chrome.panel.isEmpty }
            frame.addSubview(panel)
            chrome.overlays = [sidebar, suggestions, back, panel]

            /// Everything over the page at the size that fits the window, counted as the page does it.
            @MainActor func place() {
                let all = frame.bounds.size
                let size = min(max(min(all.width / usualWidth, all.height / usualHeight), leastSize), 1)
                if chrome.size != size { chrome.size = size; TopBar.shared.spacer?.constant = TopBar.shared.sidebarSpace }
                func put(_ view: NSView, x: CGFloat, top: CGFloat, width: CGFloat, height: CGFloat) {
                    view.frame = NSRect(x: x, y: frame.isFlipped ? top : all.height - top - height, width: width, height: height)
                }
                put(sidebar, x: 0, top: 0, width: sidebarWidth * size, height: all.height)
                // Right under the field: below the window's buttons, its own height and a small gap.
                put(suggestions, x: 18 * size - room, top: 52 + 36 * size + 3 - room, width: wide, height: tall)
                put(back, x: backX * size, top: 8 * size, width: 36 * size, height: 36 * size)
                put(panel, x: all.width - 48 * size, top: 12 * size, width: 36 * size, height: 36 * size)
            }
            place()
            chrome.resizes = NotificationCenter.default.addObserver(forName: NSWindow.didResizeNotification, object: window, queue: nil) { _ in
                MainActor.assumeIsolated { place() }
            }
        }
    }
    return true
}

@_cdecl("editotsu_chrome_update")
public func update(selected: Int32, canGoBack: Bool) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async {
        if Chrome.shared.selected != selected { withAnimation(NSWorkspace.shared.accessibilityDisplayShouldReduceMotion ? nil : .smooth(duration: 0.32)) { Chrome.shared.selected = selected } }
        if selected >= 0 { Chrome.shared.query = "" }
        withAnimation(NSWorkspace.shared.accessibilityDisplayShouldReduceMotion ? nil : .bouncy(duration: 0.4)) { Chrome.shared.canGoBack = canGoBack }
    }
}

/// An empty name means that nobody is signed in.
@_cdecl("editotsu_chrome_account")
public func account(name: UnsafePointer<CChar>, picture: UnsafePointer<CChar>) {
    guard #available(macOS 26.0, *) else { return }
    let name = String(cString: name), picture = URL(string: String(cString: picture))
    DispatchQueue.main.async {
        Chrome.shared.account = (name, picture)
        if name.isEmpty { Chrome.shared.trayOpen = false }
    }
}

@_cdecl("editotsu_chrome_modes")
public func modes(incognito: Bool, rescue: Bool, offline: Bool) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async {
        Chrome.shared.incognito = incognito
        Chrome.shared.rescue = rescue
        Chrome.shared.offline = offline
    }
}

@_cdecl("editotsu_chrome_tray_labels")
public func trayLabels(incognito: UnsafePointer<CChar>, rescue: UnsafePointer<CChar>, offline: UnsafePointer<CChar>, profile: UnsafePointer<CChar>, signOut: UnsafePointer<CChar>) {
    guard #available(macOS 26.0, *) else { return }
    let inc = String(cString: incognito), res = String(cString: rescue), off = String(cString: offline), prof = String(cString: profile), out = String(cString: signOut)
    DispatchQueue.main.async {
        Chrome.shared.trayIncognitoLabel = inc
        Chrome.shared.trayRescueLabel = res
        Chrome.shared.trayOfflineLabel = off
        Chrome.shared.trayProfileLabel = prof
        Chrome.shared.traySignOutLabel = out
    }
}

@_cdecl("editotsu_chrome_close_tray")
public func closeTray() {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { Chrome.shared.trayOpen = false }
}

@_cdecl("editotsu_chrome_focus_search")
public func focusSearch() {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { Chrome.shared.focusSearch += 1 }
}

/// The primary colour of the app's theme and the one behind the page, as ARGB.
@_cdecl("editotsu_chrome_appearance")
public func appearance(mode: Int32) {
    DispatchQueue.main.async {
        MainActor.assumeIsolated { NSApp.appearance = mode == 1 ? NSAppearance(named: .aqua) : mode == 2 ? NSAppearance(named: .darkAqua) : nil }
    }
}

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
@_cdecl("editotsu_accent")
public func accent() -> Int32 {
    guard let color = NSColor.controlAccentColor.usingColorSpace(.sRGB) else { return Int32(bitPattern: 0xFF007AFF) }
    func part(_ value: CGFloat, _ shift: UInt32) -> UInt32 { UInt32((min(max(value, 0), 1) * 255).rounded()) << shift }
    return Int32(bitPattern: 0xFF00_0000 | part(color.redComponent, 16) | part(color.greenComponent, 8) | part(color.blueComponent, 0))
}

@_cdecl("editotsu_less_motion")
public func lessMotion() -> Bool { NSWorkspace.shared.accessibilityDisplayShouldReduceMotion }

/// Whether the clock in the system's settings counts to 24.
@_cdecl("editotsu_hours_to_24")
public func hoursTo24() -> Bool { !(DateFormatter.dateFormat(fromTemplate: "j", options: 0, locale: .autoupdatingCurrent) ?? "H").contains("a") }

/// Real glass below the page. The page is drawn over all of this and leaves holes where the glass is meant to be seen, so its words lie
/// on the glass. What the glass shows is a small picture of the page's colours, as it can't see the page itself from below.
@available(macOS 26.0, *)
@MainActor final class GlassBelow: NSView {
    static let shared = GlassBelow()
    private var panes: [Int: NSGlassEffectView] = [:]

    override func hitTest(_ point: NSPoint) -> NSView? { nil }
    override var isFlipped: Bool { true }

    /// A banner of the page: its place, cut and fading as there, and in it the whole picture.
    private final class Banner {
        let box = CALayer(), picture = CALayer(), fade = CAGradientLayer()
        init() {
            box.masksToBounds = true
            box.addSublayer(picture)
            // As the page's own, in Banner.kt.
            fade.colors = [1, 0.8, 0.35, 0].map { CGColor(gray: 0, alpha: $0) }
            fade.locations = [0, 0.4, 0.7, 1]
            box.mask = fade
        }
    }
    private var banners: [Int32: Banner] = [:]

    /// Without the movements that layers make on their own.
    private func still(_ change: () -> Void) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        change()
        CATransaction.commit()
    }

    private func banner(_ id: Int32) -> Banner {
        if let known = banners[id] { return known }
        let new = Banner()
        banners[id] = new
        // Below every piece of glass.
        layer?.insertSublayer(new.box, at: 0)
        return new
    }

    func picture(_ id: Int32, _ data: Data?) {
        settle()
        still {
            guard let data, let image = NSImage(data: data)?.cgImage(forProposedRect: nil, context: nil, hints: nil) else {
                banners.removeValue(forKey: id)?.box.removeFromSuperlayer()
                return
            }
            banner(id).picture.contents = image
        }
    }

    func place(_ id: Int32, _ box: CGRect, _ picture: CGRect) {
        settle()
        still {
            let banner = banner(id)
            banner.box.frame = box
            banner.fade.frame = CGRect(origin: .zero, size: box.size)
            banner.picture.frame = picture
        }
    }

    private func settle() {
        guard let content = Chrome.shared.window?.contentView else { return }
        if superview !== content {
            wantsLayer = true
            layer?.contentsGravity = .resize
            frame = content.bounds
            autoresizingMask = [.width, .height]
            content.addSubview(self)
        }
        // The page is a layer of its own in there, which has to lie above and let something through.
        for page in content.layer?.sublayers ?? [] where page is CAMetalLayer && (page.zPosition != 1 || page.isOpaque) {
            page.zPosition = 1
            page.isOpaque = false
        }
    }

    func show(_ places: [Int: [Double]]) {
        settle()
        for (id, pane) in panes where places[id] == nil {
            pane.removeFromSuperview()
            panes[id] = nil
        }
        for (id, at) in places where at.count == 5 {
            let pane = panes[id] ?? {
                let new = NSGlassEffectView()
                new.contentView = NSView()
                addSubview(new)
                panes[id] = new
                return new
            }()
            pane.cornerRadius = at[4]
            pane.frame = NSRect(x: at[0], y: at[1], width: at[2], height: at[3])
        }
    }

    func ground(_ picture: Data) {
        settle()
        guard let image = NSImage(data: picture)?.cgImage(forProposedRect: nil, context: nil, hints: nil) else { return }
        let turn = CATransition()
        turn.type = .fade
        turn.duration = 0.6
        layer?.add(turn, forKey: "ground")
        layer?.contents = image
    }
}

/// `places` holds a line per piece of glass: its number, left, top, width, height and corners.
@_cdecl("editotsu_chrome_glass")
public func glass(places: UnsafePointer<CChar>) {
    guard #available(macOS 26.0, *) else { return }
    var all: [Int: [Double]] = [:]
    for line in String(cString: places).split(separator: "\n") {
        let parts = line.split(separator: "\t")
        if let id = parts.first.flatMap({ Int($0) }) { all[id] = parts.dropFirst().compactMap { Double($0) } }
    }
    let places = all
    DispatchQueue.main.async { MainActor.assumeIsolated { GlassBelow.shared.show(places) } }
}

@_cdecl("editotsu_chrome_picture")
public func picture(id: Int32, picture: UnsafePointer<UInt8>?, length: Int32) {
    guard #available(macOS 26.0, *) else { return }
    let picture = picture.map { Data(bytes: $0, count: Int(length)) }
    DispatchQueue.main.async { MainActor.assumeIsolated { GlassBelow.shared.picture(id, picture) } }
}

@_cdecl("editotsu_chrome_picture_place")
public func picturePlace(id: Int32, x: Double, y: Double, width: Double, height: Double, left: Double, top: Double, wide: Double, high: Double) {
    guard #available(macOS 26.0, *) else { return }
    let box = CGRect(x: x, y: y, width: width, height: height), picture = CGRect(x: left, y: top, width: wide, height: high)
    DispatchQueue.main.async { MainActor.assumeIsolated { GlassBelow.shared.place(id, box, picture) } }
}

@_cdecl("editotsu_chrome_glass_ground")
public func glassGround(picture: UnsafePointer<UInt8>, length: Int32) {
    guard #available(macOS 26.0, *) else { return }
    let picture = Data(bytes: picture, count: Int(length))
    DispatchQueue.main.async { MainActor.assumeIsolated { GlassBelow.shared.ground(picture) } }
}

/// The player takes the whole window.
@_cdecl("editotsu_chrome_watching")
public func watching(on: Bool) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async {
        MainActor.assumeIsolated {
            let chrome = Chrome.shared
            NSAnimationContext.runAnimationGroup { _ in
                chrome.overlays.forEach { $0.animator().isHidden = on }
            }
            chrome.window?.toolbar?.isVisible = !on
            if on { chrome.window?.makeFirstResponder(chrome.window?.contentView) } else { showWindowButtons(true) }
        }
    }
}

/// Keeps the window in the shape of the video. Not on the whole screen, which has its own.
@available(macOS 26.0, *)
@MainActor final class VideoShape {
    static let shared = VideoShape()
    private var shape = 0.0
    private var before: (size: NSSize, least: NSSize)?
    private var told: [NSObjectProtocol] = []

    func set(_ new: Double) {
        guard let window = Chrome.shared.window, new != shape else { return }
        if new == 0 { float(false) }
        shape = new
        if told.isEmpty {
            told = [(NSWindow.willEnterFullScreenNotification, false), (NSWindow.didExitFullScreenNotification, true)].map { name, fits in
                NotificationCenter.default.addObserver(forName: name, object: window, queue: nil) { _ in
                    MainActor.assumeIsolated {
                        if fits {
                            self.fit(window)
                            if self.requestedFloat { self.float(true) }
                        } else { self.free(window) }
                    }
                }
            }
        }
        if !window.styleMask.contains(.fullScreen) { fit(window) }
    }

    private var large: (frame: NSRect, least: NSSize)?
    private var requestedFloat = false

    /// Small, in the lower right corner and over everything else, also in other spaces.
    func float(_ on: Bool) {
        requestedFloat = on
        guard let window = Chrome.shared.window, on != (large != nil), !window.styleMask.contains(.fullScreen) else { return }
        if on {
            large = (window.frame, window.minSize)
            let ratio = shape > 0 ? shape : 16.0 / 9
            window.minSize = NSSize(width: 260, height: 260 / ratio)
            window.level = .floating
            window.collectionBehavior.insert(.canJoinAllSpaces)
            let room = window.screen?.visibleFrame ?? window.frame
            let wide = min(440, room.width / 3).rounded()
            window.setFrame(NSRect(x: room.maxX - wide - 20, y: room.minY + 20, width: wide, height: (wide / ratio).rounded()), display: true, animate: !NSWorkspace.shared.accessibilityDisplayShouldReduceMotion)
        } else if let old = large {
            large = nil
            window.level = .normal
            window.collectionBehavior.remove(.canJoinAllSpaces)
            window.minSize = old.least
            window.setFrame(old.frame, display: true, animate: !NSWorkspace.shared.accessibilityDisplayShouldReduceMotion)
        }
    }

    private func free(_ window: NSWindow) { window.resizeIncrements = NSSize(width: 1, height: 1) }

    private func fit(_ window: NSWindow) {
        guard shape > 0 else {
            free(window)
            guard let old = before else { return }
            before = nil
            window.minSize = old.least
            return resize(window, to: old.size)
        }
        if before == nil { before = (window.frame.size, window.minSize) }
        // The next episode can have another shape, also in the corner.
        window.minSize = NSSize(width: large == nil ? 480 : 260, height: (large == nil ? 480 : 260) / shape)
        window.aspectRatio = NSSize(width: shape, height: 1)
        let room = window.screen?.visibleFrame.size ?? window.frame.size
        let wide = min(window.frame.width, room.width, room.height * shape)
        resize(window, to: NSSize(width: wide.rounded(), height: (wide / shape).rounded()))
    }

    /// Around its middle, and never off the screen.
    private func resize(_ window: NSWindow, to size: NSSize) {
        let old = window.frame
        var new = NSRect(x: old.midX - size.width / 2, y: old.midY - size.height / 2, width: size.width, height: size.height)
        if let room = window.screen?.visibleFrame {
            new.origin.x = max(room.minX, min(new.minX, room.maxX - new.width))
            new.origin.y = max(room.minY, min(new.minY, room.maxY - new.height))
        }
        // Only the place is rounded: on half a point, "integral" would make it one larger.
        new.origin = NSPoint(x: new.minX.rounded(), y: new.minY.rounded())
        window.setFrame(new, display: true)
    }
}

@_cdecl("editotsu_chrome_float")
public func floatWindow(on: Bool) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { MainActor.assumeIsolated { VideoShape.shared.float(on) } }
}

@_cdecl("editotsu_chrome_video_shape")
public func videoShape(wide: Double) {
    guard #available(macOS 26.0, *) else { return }
    DispatchQueue.main.async { MainActor.assumeIsolated { VideoShape.shared.set(wide) } }
}

@MainActor private func showWindowButtons(_ shown: Bool) {
    guard #available(macOS 26.0, *), let window = Chrome.shared.window else { return }
    for kind in [NSWindow.ButtonType.closeButton, .miniaturizeButton, .zoomButton] { window.standardWindowButton(kind)?.animator().alphaValue = shown ? 1 : 0 }
}

@_cdecl("editotsu_chrome_window_buttons")
public func windowButtons(shown: Bool) {
    DispatchQueue.main.async { MainActor.assumeIsolated { showWindowButtons(shown) } }
}

@MainActor private var awake: NSObjectProtocol?

/// While a video plays, the screen doesn't go dark.
@_cdecl("editotsu_keep_awake")
public func keepAwake(on: Bool) {
    DispatchQueue.main.async {
        MainActor.assumeIsolated {
            if let old = awake { ProcessInfo.processInfo.endActivity(old); awake = nil }
            if on { awake = ProcessInfo.processInfo.beginActivity(options: [.userInitiated, .idleDisplaySleepDisabled], reason: "Playing a video") }
        }
    }
}

private let keychainService = "ani.editotsu.desktop"

@_cdecl("editotsu_keychain_set")
public func keychainSet(_ key: UnsafePointer<CChar>, _ value: UnsafePointer<CChar>) -> Bool {
    let account = String(cString: key)
    let data = Data(String(cString: value).utf8)
    let query: [String: Any] = [
        kSecClass as String: kSecClassGenericPassword,
        kSecAttrService as String: keychainService,
        kSecAttrAccount as String: account,
    ]
    let update: [String: Any] = [kSecValueData as String: data]
    let status = SecItemUpdate(query as CFDictionary, update as CFDictionary)
    if status == errSecSuccess { return true }
    if status != errSecItemNotFound { return false }
    var add = query
    add[kSecValueData as String] = data
    add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
    return SecItemAdd(add as CFDictionary, nil) == errSecSuccess
}

@_cdecl("editotsu_keychain_get")
public func keychainGet(_ key: UnsafePointer<CChar>, _ out: UnsafeMutablePointer<UInt8>, _ capacity: Int32) -> Int32 {
    let query: [String: Any] = [
        kSecClass as String: kSecClassGenericPassword,
        kSecAttrService as String: keychainService,
        kSecAttrAccount as String: String(cString: key),
        kSecReturnData as String: true,
        kSecMatchLimit as String: kSecMatchLimitOne,
    ]
    var item: CFTypeRef?
    guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess, let data = item as? Data else { return -1 }
    if data.count > Int(capacity) { return -2 }
    data.copyBytes(to: out, count: data.count)
    return Int32(data.count)
}

@_cdecl("editotsu_keychain_delete")
public func keychainDelete(_ key: UnsafePointer<CChar>) -> Bool {
    let query: [String: Any] = [
        kSecClass as String: kSecClassGenericPassword,
        kSecAttrService as String: keychainService,
        kSecAttrAccount as String: String(cString: key),
    ]
    let status = SecItemDelete(query as CFDictionary)
    return status == errSecSuccess || status == errSecItemNotFound
}

// Called only on a background worker after the person enables alerts in Settings.
@_cdecl("editotsu_request_alerts")
public func requestAlerts() -> Bool {
    guard !Thread.isMainThread, Bundle.main.bundleIdentifier != nil else { return false }
    let finished = DispatchSemaphore(value: 0)
    var allowed = false
    UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { granted, _ in
        allowed = granted
        finished.signal()
    }
    guard finished.wait(timeout: .now() + 120) == .success else { return false }
    return allowed
}

@_cdecl("editotsu_notify")
public func notify(_ id: UnsafePointer<CChar>, _ title: UnsafePointer<CChar>, _ body: UnsafePointer<CChar>) {
    guard Bundle.main.bundleIdentifier != nil else { return }
    let identifier = String(cString: id)
    let titleStr = String(cString: title)
    let bodyStr = String(cString: body)
    let center = UNUserNotificationCenter.current()
    center.getNotificationSettings { settings in
        guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
        let content = UNMutableNotificationContent()
        content.title = titleStr
        content.body = bodyStr
        content.sound = .default
        center.add(UNNotificationRequest(identifier: identifier, content: content, trigger: nil))
    }
}

private var mediaCallback: (@convention(c) (Int32, Int64) -> Void)?
private var mediaCommandsRegistered = false

/// Action codes: 1=play, 2=pause, 3=playPause, 4=stop, 5=next, 6=previous, 7=seekTo(ms).
@_cdecl("editotsu_media_controls")
public func setMediaControls(_ callback: @escaping @convention(c) (Int32, Int64) -> Void) {
    DispatchQueue.main.async {
        mediaCallback = callback
        guard !mediaCommandsRegistered else { return }
        mediaCommandsRegistered = true
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.addTarget { _ in mediaCallback?(1, 0); return .success }
        center.pauseCommand.addTarget { _ in mediaCallback?(2, 0); return .success }
        center.togglePlayPauseCommand.addTarget { _ in mediaCallback?(3, 0); return .success }
        center.stopCommand.addTarget { _ in mediaCallback?(4, 0); return .success }
        center.nextTrackCommand.addTarget { _ in mediaCallback?(5, 0); return .success }
        center.previousTrackCommand.addTarget { _ in mediaCallback?(6, 0); return .success }
        center.changePlaybackPositionCommand.addTarget { event in
            guard let pos = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            mediaCallback?(7, Int64(pos.positionTime * 1000.0))
            return .success
        }
    }
}

private var playingPicture: MPMediaItemArtwork?

@_cdecl("editotsu_media_picture")
public func mediaPicture(_ bytes: UnsafeRawPointer?, _ count: Int32) {
    let data = bytes.map { Data(bytes: $0, count: Int(count)) }
    DispatchQueue.main.async {
        playingPicture = data.flatMap { NSImage(data: $0) }.map { image in
            MPMediaItemArtwork(boundsSize: image.size) { _ in image }
        }
        let center = MPNowPlayingInfoCenter.default()
        if var info = center.nowPlayingInfo {
            info[MPMediaItemPropertyArtwork] = playingPicture
            center.nowPlayingInfo = info
        }
    }
}

@_cdecl("editotsu_media_session")
public func setMediaSession(
    _ active: Bool,
    _ title: UnsafePointer<CChar>,
    _ subtitle: UnsafePointer<CChar>,
    _ playing: Bool,
    _ positionSec: Double,
    _ durationSec: Double,
    _ rate: Double,
    _ canNext: Bool,
    _ canPrevious: Bool
) {
    let titleStr = String(cString: title)
    let subtitleStr = String(cString: subtitle)
    DispatchQueue.main.async {
        let infoCenter = MPNowPlayingInfoCenter.default()
        let cmdCenter = MPRemoteCommandCenter.shared()
        if !active {
            infoCenter.nowPlayingInfo = nil
            infoCenter.playbackState = .stopped
            cmdCenter.nextTrackCommand.isEnabled = false
            cmdCenter.previousTrackCommand.isEnabled = false
            cmdCenter.changePlaybackPositionCommand.isEnabled = false
            return
        }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: titleStr,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: positionSec,
            MPNowPlayingInfoPropertyPlaybackRate: playing ? rate : 0.0,
        ]
        info[MPMediaItemPropertyArtwork] = playingPicture
        if !subtitleStr.isEmpty { info[MPMediaItemPropertyAlbumTitle] = subtitleStr }
        if durationSec > 0 { info[MPMediaItemPropertyPlaybackDuration] = durationSec }
        infoCenter.nowPlayingInfo = info
        infoCenter.playbackState = playing ? .playing : .paused
        cmdCenter.nextTrackCommand.isEnabled = canNext
        cmdCenter.previousTrackCommand.isEnabled = canPrevious
        cmdCenter.changePlaybackPositionCommand.isEnabled = durationSec > 0
    }
}


@_cdecl("editotsu_display_preferences")
public func displayPreferences() -> Int32 {
    let workspace = NSWorkspace.shared
    return (workspace.accessibilityDisplayShouldReduceMotion ? 1 : 0)
        | (workspace.accessibilityDisplayShouldReduceTransparency ? 2 : 0)
        | (workspace.accessibilityDisplayShouldIncreaseContrast ? 4 : 0)
}

/// 0 opens files, 1 saves a file, 2 chooses a directory. Copy both strings before returning to Java.
@_cdecl("editotsu_file_sheet")
public func fileSheet(_ kind: Int32, _ value: UnsafePointer<CChar>,
                      _ callback: @escaping @convention(c) (UnsafePointer<CChar>?) -> Void) {
    let argument = String(cString: value)
    DispatchQueue.main.async {
        guard #available(macOS 26.0, *), let window = Chrome.shared.window else { callback(nil); return }
        let panel: NSSavePanel
        if kind == 1 {
            panel = NSSavePanel()
            panel.nameFieldStringValue = argument
            let ext = (argument as NSString).pathExtension
            if !ext.isEmpty, let type = UTType(filenameExtension: ext) {
                panel.allowedContentTypes = [type]
                panel.allowsOtherFileTypes = false
                panel.isExtensionHidden = false
            }
        } else {
            let open = NSOpenPanel()
            open.canChooseDirectories = kind == 2
            open.canChooseFiles = kind == 0
            open.allowsMultipleSelection = kind == 0
            if kind == 2 {
                if !argument.isEmpty { open.directoryURL = URL(fileURLWithPath: argument, isDirectory: true) }
            } else {
                open.allowedContentTypes = argument.split(separator: ",").compactMap { UTType(filenameExtension: String($0)) }
            }
            panel = open
        }
        panel.beginSheetModal(for: window) { answer in
            guard answer == .OK else { callback(nil); return }
            let urls = (panel as? NSOpenPanel)?.urls ?? [panel.url].compactMap { $0 }
            guard let data = try? JSONEncoder().encode(urls.map { $0.path }) else { callback(nil); return }
            String(decoding: data, as: UTF8.self).withCString { callback($0) }
        }
    }
}
