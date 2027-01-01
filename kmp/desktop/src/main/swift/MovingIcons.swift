import SwiftUI

/// The sidebar's icons, drawn here and not taken from the system, so that their parts can move by themselves: a page turns, a
/// bell's clapper follows late. Everything is drawn on a field of 24 by 24.
@available(macOS 26.0, *)
struct MovingIcon: View {
    let name: String
    let chosen: Bool
    /// Goes up by one each time it shall move.
    let turn: Int

    var body: some View {
        KeyframeAnimator(initialValue: 1.0, trigger: turn) { time in
            IconDrawing(name: name, time: time, fill: chosen ? 1 : 0).animation(.easeInOut(duration: 0.35), value: chosen)
        } keyframes: { _ in
            MoveKeyframe(0)
            LinearKeyframe(1, duration: IconDrawing.seconds(name))
        }
        .accessibilityHidden(true)
    }
}

/// An icon at one moment: `time` runs from 0 to 1, and it looks the same at both ends. `fill` is how far its colour has flowed in.
@available(macOS 26.0, *)
struct IconDrawing: View, Animatable {
    let name: String
    var time: Double
    var fill: Double
    var animatableData: AnimatablePair<Double, Double> {
        get { .init(time, fill) }
        set { time = newValue.first; fill = newValue.second }
    }

    static func seconds(_ name: String) -> Double {
        switch name {
        case "bell": 1.1
        case "calendar", "book", "bubbles": 0.9
        default: 0.75
        }
    }

    var body: some View {
        Canvas { canvas, size in
            canvas.scaleBy(x: size.width / 24, y: size.height / 24)
            canvas.drawLayer { layer in
                if fill < 1 { draw(Pen(context: layer, solid: false)) }
                guard fill > 0 else { return }
                // The colour flows in from the middle and takes the lines' place.
                let flow = Path(ellipseIn: CGRect(x: 12, y: 12, width: 0, height: 0).insetBy(dx: -18 * fill, dy: -18 * fill))
                var empty = layer
                empty.blendMode = .destinationOut
                empty.fill(flow, with: .color(.black))
                layer.clip(to: flow)
                layer.drawLayer { draw(Pen(context: $0, solid: true)) }
            }
        }
        .aspectRatio(1, contentMode: .fit)
    }

    private func draw(_ pen: Pen) {
        switch name {
        case "house": house(pen)
        case "clapper": clapper(pen)
        case "book": book(pen)
        case "calendar": calendar(pen)
        case "cards": cards(pen)
        case "shelf": shelf(pen)
        case "bubbles": bubbles(pen)
        case "bell": bell(pen)
        default: gear(pen)
        }
    }

    // MARK: How it moves

    /// How far something is that goes on between two moments, starting and ending softly.
    private func part(_ from: Double, _ to: Double) -> Double {
        let at = min(max((time - from) / (to - from), 0), 1)
        return at * at * (3 - 2 * at)
    }

    /// There between the first two moments, and back between the last two.
    private func there(_ from: Double, _ full: Double, _ leaves: Double, _ back: Double) -> Double { part(from, full) - part(leaves, back) }

    // MARK: What they are

    /// The door opens and closes.
    private func house(_ pen: Pen) {
        pen.body(.corners([(12, 3.4), (20.2, 10.3), (20.2, 20.4), (3.8, 20.4), (3.8, 10.3)], round: 2))
        pen.hole(.corners([(9.3, 20.4), (9.3, 13.6), (14.7, 13.6), (14.7, 20.4)], round: 0.8, closed: false))
        let open = there(0, 0.4, 0.55, 1)
        guard open > 0 else { return }
        let edge = 9.3 + 5.4 * cos(open * 1.25), nearer = 1.5 * sin(open * 1.25)
        pen.faded(open) { $0.solid(.corners([(9.3, 13.6), (edge, 13.6 + nearer), (edge, 20.4 + nearer * 0.6), (9.3, 20.4)], round: 0.3)) }
    }

    /// Opens wide and claps shut.
    private func clapper(_ pen: Pen) {
        pen.body(.box(3.6, 10.6, 20.4, 20.2, round: 2.4))
        let shut = time < 0.52 ? pow(min(max((time - 0.36) / 0.16, 0), 1), 2) : 1 - part(0.66, 1)
        let angle = -9 - 21 * part(0, 0.36) * (time < 0.52 ? 1 : 0)
        pen.turned(time < 0.52 ? angle * (1 - shut) : -9 * (1 - shut), around: (4.4, 9.6)) { bar in
            bar.body(.box(3.6, 5.8, 20.4, 9.4, round: 1.3))
            for x in [8.0, 12.6, 17.2] { bar.line([(x + 0.9, 5.8), (x - 0.9, 9.4)]) }
        }
    }

    /// Two pages turn, from left to right as in a manga.
    private func book(_ pen: Pen) {
        func page(_ way: Double, lifts: Double) -> Path {
            var path = Path()
            let out = 12 + 8.6 * way
            path.move(to: CGPoint(x: 12, y: 6.8))
            path.addQuadCurve(to: CGPoint(x: out, y: 5 - lifts), control: CGPoint(x: 12 + 4 * way, y: 4.4 - lifts * 1.3))
            path.addLine(to: CGPoint(x: out, y: 17.8 - lifts))
            path.addQuadCurve(to: CGPoint(x: 12, y: 19.6), control: CGPoint(x: 12 + 4 * way, y: 17.2 - lifts * 1.3))
            path.closeSubpath()
            return path
        }
        pen.body(page(-1, lifts: 0))
        pen.body(page(1, lifts: 0))
        pen.line([(12, 6.8), (12, 19.6)])
        for (from, to) in [(0.0, 0.66), (0.3, 1.0)] {
            let gone = part(from, to)
            if gone > 0, gone < 1 { pen.sheet(page(-cos(.pi * gone), lifts: 2.2 * sin(.pi * gone))) }
        }
    }

    /// The page is lifted off, and the days of the next one come one by one.
    private func calendar(_ pen: Pen) {
        pen.body(.box(3.6, 5, 20.4, 20.4, round: 3))
        pen.line([(3.6, 9.8), (20.4, 9.8)])
        for x in [8.0, 16.0] { pen.stick([(x, 3), (x, 6.6)]) }
        let lifted = part(0, 0.45)
        for (index, day) in [(8.0, 13.2), (12.0, 13.2), (16.0, 13.2), (8.0, 17.0), (12.0, 17.0)].enumerated() {
            let old = time < 0.45, size = old ? 1 - part(0, 0.3) : part(0.4 + Double(index) * 0.08, 0.64 + Double(index) * 0.08)
            let y = old ? 9.8 + (day.1 - 9.8) * (1 - lifted) : day.1
            if size > 0 { pen.dot(day.0, y, 1.1 * size) }
        }
        if lifted > 0, lifted < 1 {
            let y = 20.4 - 10.6 * lifted, out = 1.6 * sin(.pi * lifted)
            var edge = Path()
            edge.move(to: CGPoint(x: 3.6, y: 9.8))
            edge.addLine(to: CGPoint(x: 3.6 - out * 0.4, y: y))
            edge.addQuadCurve(to: CGPoint(x: 20.4 + out * 0.4, y: y), control: CGPoint(x: 12, y: y + out))
            edge.addLine(to: CGPoint(x: 20.4, y: 9.8))
            pen.line(edge)
        }
    }

    /// The front card is put away and the ones behind it move up.
    private func cards(_ pen: Pen) {
        let moved = part(0, 1)
        func card(_ place: Double) {
            let behind = min(max(place, 0), 1), far = max(place, 0)
            let seen = place < 0 ? 1 + place * 1.6 : place > 2 ? 3 - place : 1
            guard seen > 0 else { return }
            let side = 3.6 + 2 * far, top = place <= 1 ? 9.2 - 3 * behind : 6.2 - 2.8 * (place - 1)
            let tall = 11.2 * (1 - behind), down = place < 0 ? -place * 5 : 0
            pen.faded(seen) { pen in
                if tall < 0.4 { pen.stick([(side + 0.8, top), (23.2 - side, top)]); return }
                pen.body(.box(side, top + down, 24 - side, top + down + tall, round: min(2.6, tall / 2)))
                let size = max(1 - behind * 1.8, 0), y = top + down + tall / 2
                if size > 0 { pen.mark(.corners([(10.2, y - 2.9 * size), (10.2 + 4.9 * size, y), (10.2, y + 2.9 * size)], round: 0.5)) }
            }
        }
        // From the back to the front; the last one only comes while they move.
        for place in [3.0, 2, 1, 0] where moved > 0 && moved < 1 || place < 3 { card(place - (moved < 1 ? moved : 0)) }
    }

    /// The last book stands up, and falls back against the others.
    private func shelf(_ pen: Pen) {
        pen.body(.box(3.4, 4.2, 7.6, 20.2, round: 1.1))
        pen.line([(3.4, 8), (7.6, 8)])
        // Filled, two books side by side still are two.
        if pen.solid { pen.gap(.box(7.6, 6, 11.8, 20.2, round: 1.1), wide: 3.2) }
        pen.body(.box(7.6, 6, 11.8, 20.2, round: 1.1))
        pen.line([(7.6, 16.4), (11.8, 16.4)])
        // It falls faster and faster, and gives a little once it has hit them.
        let fall = min(max((time - 0.42) / 0.26, 0), 1), after = min(max((time - 0.68) / 0.32, 0), 1)
        let upright = part(0, 0.36) * (1 - fall * fall) + (after > 0 ? 0.16 * sin(.pi * after) * (1 - after) : 0)
        pen.turned(-14 * (1 - upright), around: (16.3, 20.2)) { book in
            book.body(.box(16.3, 4.8, 20.3, 20.2, round: 1.1))
            book.line([(16.3, 8.6), (20.3, 8.6)])
        }
    }

    /// One says something, the other answers: first the bubble, then its words.
    private func bubbles(_ pen: Pen) {
        pen.scaled(1 - 0.35 * (part(0, 0.12) - part(0.12, 0.42)), around: (4, 14.6)) { $0.body(.bubble(3, 3.8, 15.6, 12.6, tail: (4, 15.6), left: true)) }
        pen.scaled(1 - part(0, 0.16) + part(0.28, 0.58), around: (20, 20.4)) { bubble in
            bubble.gap(.bubble(8.6, 8.8, 21, 18, tail: (20, 21), left: false))
            bubble.body(.bubble(8.6, 8.8, 21, 18, tail: (20, 21), left: false))
            for (y, end, from) in [(11.9, 17.8, 0.52), (14.9, 15.6, 0.72)] {
                let said = time < 0.2 ? 1 : part(from, from + 0.26)
                if said > 0 { bubble.line([(11.8, y), (11.8 + (end - 11.8) * said, y)]) }
            }
        }
    }

    /// Swings and comes to rest. What strikes it follows a little later, and then one hears it.
    private func bell(_ pen: Pen) {
        func swing(_ at: Double) -> Double { at <= 0 || at >= 1 ? 0 : sin(at * .pi * 5) * pow(1 - at, 1.6) }
        let top = (12.0, 3.4)
        pen.turned(26 * swing(time - 0.05), around: top) { $0.stick(.arc(12, 17.6, 2.7, from: 25, to: 155)) }
        pen.turned(17 * swing(time), around: top) { bell in
            var path = Path()
            path.move(to: CGPoint(x: 12, y: 3.4))
            path.addCurve(to: CGPoint(x: 6.6, y: 9.4), control1: CGPoint(x: 8.8, y: 3.4), control2: CGPoint(x: 6.6, y: 5.8))
            path.addCurve(to: CGPoint(x: 4.6, y: 15.4), control1: CGPoint(x: 6.6, y: 13), control2: CGPoint(x: 5.6, y: 13.8))
            path.addQuadCurve(to: CGPoint(x: 5.6, y: 17.2), control: CGPoint(x: 3.8, y: 17.2))
            path.addLine(to: CGPoint(x: 18.4, y: 17.2))
            path.addQuadCurve(to: CGPoint(x: 19.4, y: 15.4), control: CGPoint(x: 20.2, y: 17.2))
            path.addCurve(to: CGPoint(x: 17.4, y: 9.4), control1: CGPoint(x: 18.4, y: 13.8), control2: CGPoint(x: 17.4, y: 13))
            path.addCurve(to: CGPoint(x: 12, y: 3.4), control1: CGPoint(x: 17.4, y: 5.8), control2: CGPoint(x: 15.2, y: 3.4))
            path.closeSubpath()
            bell.body(path)
        }
        for from in [0.08, 0.34] {
            let out = min(max((time - from) / 0.36, 0), 1)
            guard out > 0, out < 1 else { continue }
            pen.faded(sin(.pi * out)) { wave in
                wave.stick(.arc(12, 8.6, 7.6 + 2.8 * out, from: -28, to: 18))
                wave.stick(.arc(12, 8.6, 7.6 + 2.8 * out, from: 162, to: 208))
            }
        }
    }

    /// Draws itself together, turns, and opens again.
    private func gear(_ pen: Pen) {
        let turned = part(0, 1)
        pen.scaled(1 - 0.42 * sin(.pi * part(0, 0.95)), around: (12, 12)) { pen in
            pen.turned(180 * turned, around: (12, 12)) { gear in
                gear.body(.gear(teeth: 8, outer: 9.2, inner: 7))
                gear.ring(12, 12, 3)
            }
        }
    }
}

/// Draws the same icon as lines or filled. In a filled one, what lies inside is cut out.
@available(macOS 26.0, *)
private struct Pen {
    var context: GraphicsContext
    let solid: Bool
    private static let thin = StrokeStyle(lineWidth: 1.5, lineCap: .round, lineJoin: .round)
    private var ink: GraphicsContext.Shading { .style(.tint) }
    private var cut: GraphicsContext { var cut = context; cut.blendMode = .destinationOut; cut.opacity = 1; return cut }

    /// The thing itself. Nothing behind it shines through.
    func body(_ path: Path) {
        cut.fill(path, with: .color(.black))
        if solid { context.fill(path, with: ink) }
        context.stroke(path, with: ink, style: Self.thin)
    }

    /// A line inside of it.
    func line(_ path: Path) { solid ? cut.stroke(path, with: .color(.black), style: Self.thin) : context.stroke(path, with: ink, style: Self.thin) }
    func line(_ points: [(Double, Double)]) { line(.corners(points, round: 0, closed: false)) }

    /// A line of its own, outside.
    func stick(_ path: Path) { context.stroke(path, with: ink, style: Self.thin) }
    func stick(_ points: [(Double, Double)]) { stick(.corners(points, round: 0, closed: false)) }

    /// Something one can look through when it is filled.
    func hole(_ path: Path) { if solid { cut.fill(path, with: .color(.black)) } else { line(path) } }
    func mark(_ path: Path) { if solid { cut.fill(path, with: .color(.black)) } else { context.fill(path, with: ink) } }
    func dot(_ x: Double, _ y: Double, _ size: Double) { mark(Path(ellipseIn: CGRect(x: x - size, y: y - size, width: 2 * size, height: 2 * size))) }
    func ring(_ x: Double, _ y: Double, _ size: Double) { hole(Path(ellipseIn: CGRect(x: x - size, y: y - size, width: 2 * size, height: 2 * size))) }
    func solid(_ path: Path) { context.fill(path, with: ink) }

    /// A page in the air, over the others.
    func sheet(_ path: Path) {
        cut.fill(path, with: .color(.black))
        if solid { context.fill(path, with: ink); cut.stroke(path, with: .color(.black), style: Self.thin) } else { context.stroke(path, with: ink, style: Self.thin) }
    }

    /// Room around something that lies in front of something else.
    func gap(_ path: Path, wide: Double = 4.4) { cut.stroke(path, with: .color(.black), style: StrokeStyle(lineWidth: wide, lineJoin: .round)) }

    func turned(_ degrees: Double, around: (Double, Double), _ draw: (Pen) -> Void) {
        var pen = self
        pen.context.translateBy(x: around.0, y: around.1)
        pen.context.rotate(by: .degrees(degrees))
        pen.context.translateBy(x: -around.0, y: -around.1)
        draw(pen)
    }

    func scaled(_ size: Double, around: (Double, Double), _ draw: (Pen) -> Void) {
        guard size > 0.01 else { return }
        var pen = self
        pen.context.translateBy(x: around.0, y: around.1)
        pen.context.scaleBy(x: size, y: size)
        pen.context.translateBy(x: -around.0, y: -around.1)
        draw(pen)
    }

    func faded(_ seen: Double, _ draw: (Pen) -> Void) {
        var pen = self
        pen.context.opacity *= seen
        draw(pen)
    }
}

private extension Path {
    static func box(_ left: Double, _ top: Double, _ right: Double, _ bottom: Double, round: Double) -> Path {
        Path(roundedRect: CGRect(x: left, y: top, width: right - left, height: bottom - top), cornerRadius: round, style: .continuous)
    }

    static func corners(_ points: [(Double, Double)], round: Double, closed: Bool = true) -> Path {
        let all = points.map { CGPoint(x: $0.0, y: $0.1) }
        var path = Path()
        guard let first = all.first, let last = all.last else { return path }
        if closed { path.move(to: CGPoint(x: (first.x + last.x) / 2, y: (first.y + last.y) / 2)) } else { path.move(to: first) }
        for index in (closed ? 0 : 1)..<(closed ? all.count : all.count - 1) { path.addArc(tangent1End: all[index], tangent2End: all[(index + 1) % all.count], radius: round) }
        if closed { path.closeSubpath() } else { path.addLine(to: last) }
        return path
    }

    static func arc(_ x: Double, _ y: Double, _ size: Double, from: Double, to: Double) -> Path {
        var path = Path()
        path.addArc(center: CGPoint(x: x, y: y), radius: size, startAngle: .degrees(from), endAngle: .degrees(to), clockwise: false)
        return path
    }

    /// Something said, with its tail at the lower left or right.
    static func bubble(_ left: Double, _ top: Double, _ right: Double, _ bottom: Double, tail: (Double, Double), left isLeft: Bool) -> Path {
        let inner = isLeft ? left + 5.4 : right - 5.4, outer = isLeft ? left + 0.9 : right - 0.9
        let point = Path.corners([(outer, bottom - 3.4), tail, (inner, bottom - 0.4)], round: 0.5)
        return box(left, top, right, bottom, round: 3.4).union(point)
    }

    static func gear(teeth: Int, outer: Double, inner: Double) -> Path {
        let step = 2 * Double.pi / Double(teeth)
        var points: [(Double, Double)] = []
        for tooth in 0..<teeth {
            for (part, far) in [(-0.30, inner), (-0.17, outer), (0.17, outer), (0.30, inner)] {
                let angle = (Double(tooth) + part) * step
                points.append((12 + far * sin(angle), 12 - far * cos(angle)))
            }
        }
        return corners(points, round: 0.7)
    }
}
