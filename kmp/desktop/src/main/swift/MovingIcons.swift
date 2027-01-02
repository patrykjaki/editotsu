import SwiftUI

/// The sidebar's icons, drawn here and not taken from the system, so that their parts can move by themselves. As in the phone's
/// bar, nothing comes or goes while they move: each part gives way and springs back to its place. Everything is drawn on a
/// field of 24 by 24, and at rest its lines lie on whole pixels.
@available(macOS 26.0, *)
struct MovingIcon: View {
    let name: String
    let chosen: Bool
    /// Goes up by one each time it shall move.
    let turn: Int

    var body: some View {
        KeyframeAnimator(initialValue: 1.0, trigger: turn) { time in
            IconDrawing(name: name, time: time, fill: chosen ? 1 : 0).animation(.easeOut(duration: 0.18), value: chosen)
        } keyframes: { _ in
            MoveKeyframe(0)
            LinearKeyframe(1, duration: IconDrawing.seconds(name))
        }
        .accessibilityHidden(true)
    }
}

/// An icon at one moment: `time` runs from 0 to 1, and it looks the same at both ends. `fill` goes from lines to the filled one.
@available(macOS 26.0, *)
struct IconDrawing: View, Animatable {
    let name: String
    var time: Double
    var fill: Double
    @Environment(\.displayScale) private var scale
    var animatableData: AnimatablePair<Double, Double> {
        get { .init(time, fill) }
        set { time = newValue.first; fill = newValue.second }
    }

    static func seconds(_ name: String) -> Double {
        switch name {
        case "bell": 1.1
        case "calendar", "bubbles": 0.9
        default: 0.75
        }
    }

    var body: some View {
        Canvas { canvas, size in
            let grid = Grid(pixels: (min(size.width, size.height) * scale).rounded())
            canvas.scaleBy(x: grid.unit / scale, y: grid.unit / scale)
            canvas.drawLayer { layer in
                // Added up, both are as dense as one of them.
                layer.blendMode = .plusLighter
                for (solid, seen) in [(false, 1 - fill), (true, fill)] where seen > 0 {
                    layer.opacity = seen
                    layer.drawLayer { draw(Pen(context: $0, solid: solid, grid: grid)) }
                }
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
        case "note": note(pen)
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

    /// Pressed at once, and back on a spring, a little beyond its place and home. Starts after so many seconds.
    private func push(after: Double = 0) -> Double {
        let at = time * Self.seconds(name) - after, press = 0.08
        guard at > 0, time < 1 else { return 0 }
        if at < press { let left = 1 - at / press; return 1 - left * left }
        let since = at - press, speed = 17.0, loss = 0.52 * speed, swing = (speed * speed - loss * loss).squareRoot()
        return exp(-loss * since) * (cos(swing * since) + loss / swing * sin(swing * since)) * (1 - part(0.85, 1))
    }

    /// From 0 to 1 within so many seconds: quick at first, then slower and slower.
    private func glide(_ seconds: Double) -> Double {
        let at = min(time * Self.seconds(name) / seconds, 1)
        return at < 1 ? 1 - pow(1 - at, 2.4) : 1
    }

    // MARK: What they are

    /// Gives way like something soft that stands on the floor.
    private func house(_ pen: Pen) {
        let push = push()
        pen.scaled(1 + 0.07 * push, 1 - 0.16 * push, around: (12, 20.4)) { pen in
            pen.body(pen.corners([(12, 3.4), (20.2, 10.3), (20.2, 20.4), (3.8, 20.4), (3.8, 10.3)], round: 2))
            pen.hole(pen.corners([(9.3, 20.4), (9.3, 13.6), (14.7, 13.6), (14.7, 20.4)], round: 0.8, closed: false))
        }
    }

    /// Opens, claps shut, and the board feels it.
    private func clapper(_ pen: Pen) {
        let now = time * Self.seconds(name), shut = 0.3
        let open = now < 0.16 ? 1 - pow(1 - now / 0.16, 2) : max(1 - pow((now - 0.16) / (shut - 0.16), 2), 0)
        let after = min(max((now - shut) / 0.16, 0), 1), again = min(max((now - shut - 0.16) / 0.1, 0), 1)
        let angle = 25 * (now < shut ? open : 0) + 5 * sin(.pi * after) + 1.4 * sin(.pi * again)
        let knock = now > shut ? sin(min((now - shut) / 0.22, 1) * .pi) : 0
        pen.scaled(1 + 0.02 * knock, 1 - 0.07 * knock, around: (12, 20.2)) { pen in
            // Shut, both are one board, and share the line between them.
            let left = pen.on(3.6), right = pen.on(20.4), joint = pen.on(9.4), top = pen.on(4.4)
            pen.body(.board(left, joint, right, pen.on(20.2), above: 0.5, below: 2.6))
            pen.turned(-angle, around: (left, joint)) { bar in
                bar.body(.board(left, top, right, joint, above: 2.2, below: 0.5))
                if bar.solid { bar.line([(left + 0.8, joint), (right - 0.8, joint)]) }
                for x in [8.2, 12.8, 17.4] { bar.line(.corners([(x + 1.1, top), (x - 1.1, joint)], round: 0, closed: false)) }
            }
        }
    }

    /// A page is turned, from left to right as in a manga. It lifts off from the left one and becomes the right one.
    private func book(_ pen: Pen) {
        func page(_ way: Double, lifts: Double = 0) -> Path {
            var path = Path()
            let out = 12 + (pen.on(20.6) - 12) * way, near = 12 + 4 * way
            path.move(to: CGPoint(x: 12, y: 6.8))
            path.addQuadCurve(to: CGPoint(x: out, y: 5 - lifts), control: CGPoint(x: near, y: 4.4 - lifts * 1.4))
            path.addLine(to: CGPoint(x: out, y: 17.8 - lifts))
            path.addQuadCurve(to: CGPoint(x: 12, y: 19.6), control: CGPoint(x: near, y: 17.2 - lifts * 1.4))
            path.closeSubpath()
            return path
        }
        let turned = glide(0.52), air = sin(.pi * turned), push = push()
        pen.scaled(1 + 0.03 * push, 1 - 0.06 * push, around: (12, 19.6)) { pen in
            pen.body(page(-1))
            pen.body(page(1))
            // At both ends it lies exactly on one of them.
            if air > 0.001 { pen.sheet(page(-cos(.pi * turned), lifts: 2.4 * air), apart: min(air * 2, 1)) }
            pen.line([(12, 6.8), (12, 19.6)])
        }
    }

    /// Its rings are pressed in, and that runs through the days one after the other.
    private func calendar(_ pen: Pen) {
        let push = push()
        pen.scaled(1 + 0.03 * push, 1 - 0.07 * push, around: (12, 20.4)) { pen in
            pen.body(pen.box(3.6, 5, 20.4, 20.4, round: 3))
            pen.line([(3.6, 9.8), (20.4, 9.8)])
            for x in [8.0, 16.0] { pen.stick([(x, 3 + 1.2 * push), (x, 6.6 + 1.2 * push)], still: push == 0) }
            for (index, day) in [(8.0, 13.2), (12.0, 13.2), (16.0, 13.2), (8.0, 17.0), (12.0, 17.0)].enumerated() {
                pen.dot(pen.on(day.0), pen.on(day.1), 1.1 * (1 - 0.6 * self.push(after: 0.05 + 0.045 * Double(index))))
            }
        }
    }

    /// Bounces to a beat and springs back.
    private func note(_ pen: Pen) {
        let bounce = push(), follow = push(after: 0.09)
        pen.scaled(1 + 0.05 * follow, 1 - 0.12 * follow, around: (12, 19.6)) { pen in
            pen.turned(-7 * bounce, around: (12, 18)) { pen in
                let lx = pen.on(9.8), rx = pen.on(18.6)
                pen.stick([(lx, 17.0), (lx, 6.2)], still: bounce == 0)
                pen.stick([(rx, 15.2), (rx, 4.4)], still: bounce == 0)
                pen.body(pen.corners([(9.8, 6.2), (18.6, 4.4), (18.6, 7.4), (9.8, 9.2)], round: 0.8))
                pen.body(Path(ellipseIn: CGRect(x: lx - 5.2, y: 15.2, width: 5.4, height: 4.2)))
                pen.body(Path(ellipseIn: CGRect(x: rx - 5.2, y: 13.4, width: 5.4, height: 4.2)))
            }
        }
    }

    /// The front card tips on its corner as if it were flicked, and the ones behind hop after it, one by one.
    private func cards(_ pen: Pen) {
        let first = push(), second = push(after: 0.07), third = push(after: 0.14)
        let left = pen.on(3.6), top = pen.on(9.2), bottom = pen.on(20.4)
        // They never come down onto the card in front.
        func behind(_ y: Double, _ half: Double, _ hop: Double) {
            pen.moved(0, -1.7 * max(hop, -0.25)) { $0.stick([(12 - half * (1 + 0.1 * hop), y), (12 + half * (1 + 0.1 * hop), y)], still: false) }
        }
        behind(pen.on(3.4), 3.6, third)
        behind(pen.on(6.2), 5.6, second)
        pen.turned(-7 * first, around: (left + 2, bottom)) { pen in
            pen.body(.box(left, top, 24 - left, bottom, round: 2.6))
            let middle = (top + bottom) / 2
            pen.scaled(1 + 0.22 * second, around: (12, middle)) { $0.mark(.corners([(10.2, middle - 2.9), (15.1, middle), (10.2, middle + 2.9)], round: 0.5)) }
        }
    }

    /// The last book is pulled upright and falls back. The others feel it.
    private func shelf(_ pen: Pen) {
        let now = time * Self.seconds(name), up = 0.15, hit = 0.34
        let fall = min(max((now - up - 0.03) / (hit - up - 0.03), 0), 1)
        let after = now > hit ? exp(-9 * (now - hit)) * (1 - part(0.85, 1)) : 0
        let upright = now < up ? 1 - pow(1 - now / up, 2) : now < hit ? 1 - fall * fall : 0.22 * after * abs(sin((now - hit) * 15))
        let knock = now > hit ? 2.6 * after * sin((now - hit) * 17) : 0
        pen.turned(-knock, around: (3.4, 20.2)) { pen in
            pen.body(pen.box(3.4, 4.2, 7.6, 20.2, round: 1.1))
            pen.line([(3.4, 8), (7.6, 8)])
            // Filled, two books side by side still are two.
            if pen.solid { pen.gap(pen.box(7.6, 6, 11.8, 20.2, round: 1.1), wide: 3.2) }
            pen.body(pen.box(7.6, 6, 11.8, 20.2, round: 1.1))
            pen.line([(7.6, 16.4), (11.8, 16.4)])
        }
        pen.turned(-14 * (1 - upright), around: (16.3, 20.2)) { book in
            book.body(.box(16.3, 4.8, 20.3, 20.2, round: 1.1))
            book.line([(16.3, 8.6), (20.3, 8.6)])
        }
    }

    /// One says something and the other answers: each hops out of the other's way.
    private func bubbles(_ pen: Pen) {
        let first = push(), second = push(after: 0.14)
        pen.moved(-1.5 * first + 0.5 * second, -1.9 * first + 0.5 * second) { pen in
            pen.scaled(1 + 0.05 * first, around: (9, 9)) { $0.body($0.bubble(3, 3.8, 15.6, 12.6, tail: (4, 15.6), left: true)) }
        }
        pen.moved(1.2 * second, 1.5 * second) { pen in
            pen.scaled(1 - 0.06 * first + 0.05 * second, around: (15, 14)) { bubble in
                let shape = bubble.bubble(8.6, 8.8, 21, 18, tail: (20, 21), left: false)
                bubble.gap(shape)
                bubble.body(shape)
                bubble.line([(11.8, 11.9), (17.8, 11.9)])
                bubble.line([(11.8, 14.9), (15.6, 14.9)])
            }
        }
    }

    /// Swings and comes to rest. What strikes it follows a little later.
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
    }

    /// Turns on by two teeth, a little too far, and back into place.
    private func gear(_ pen: Pen) {
        let now = time * Self.seconds(name), speed = 13.0, loss = 0.62 * speed, swing = (speed * speed - loss * loss).squareRoot()
        let left = exp(-loss * now) * (cos(swing * now) + loss / swing * sin(swing * now)) * (1 - part(0.85, 1))
        pen.turned(-90 * left, around: (12, 12)) { gear in
            gear.body(.gear(teeth: 8, outer: 9.2, inner: 7))
            gear.ring(12, 12, 3)
        }
    }
}

/// The pixels under the field. A line is a whole number of them wide, and the field has a middle that fits such a line.
private struct Grid {
    /// Pixels of one step on the field, and the width of a line in steps.
    let unit: Double, line: Double

    init(pixels: Double) {
        let wide = max((pixels / 16).rounded(), 1)
        let field = pixels.truncatingRemainder(dividingBy: 2) == wide.truncatingRemainder(dividingBy: 2) ? pixels : pixels - 1
        unit = max(field, 1) / 24
        line = wide / unit
    }

    /// The nearest place where a line fills its pixels. Left and right of the middle alike.
    func on(_ place: Double) -> Double { 12 + ((place - 12) * unit).rounded() / unit }
}

/// Draws the same icon as lines or filled. In a filled one, what lies inside is cut out.
@available(macOS 26.0, *)
private struct Pen {
    var context: GraphicsContext
    let solid: Bool
    let grid: Grid
    private var thin: StrokeStyle { StrokeStyle(lineWidth: grid.line, lineCap: .round, lineJoin: .round) }
    private var ink: GraphicsContext.Shading { .style(.tint) }
    private var cut: GraphicsContext { var cut = context; cut.blendMode = .destinationOut; cut.opacity = 1; return cut }

    func on(_ place: Double) -> Double { grid.on(place) }
    func box(_ left: Double, _ top: Double, _ right: Double, _ bottom: Double, round: Double) -> Path { .box(on(left), on(top), on(right), on(bottom), round: round) }
    func corners(_ points: [(Double, Double)], round: Double, closed: Bool = true) -> Path { .corners(points.map { (on($0.0), on($0.1)) }, round: round, closed: closed) }
    func bubble(_ left: Double, _ top: Double, _ right: Double, _ bottom: Double, tail: (Double, Double), left isLeft: Bool) -> Path {
        .bubble(on(left), on(top), on(right), on(bottom), tail: tail, left: isLeft)
    }

    /// The thing itself. Nothing behind it shines through.
    func body(_ path: Path) {
        cut.fill(path, with: .color(.black))
        if solid { context.fill(path, with: ink) }
        context.stroke(path, with: ink, style: thin)
    }

    /// A line inside of it.
    func line(_ path: Path) { solid ? cut.stroke(path, with: .color(.black), style: thin) : context.stroke(path, with: ink, style: thin) }
    func line(_ points: [(Double, Double)]) { line(corners(points, round: 0, closed: false)) }

    /// A line of its own, outside.
    func stick(_ path: Path) { context.stroke(path, with: ink, style: thin) }
    func stick(_ points: [(Double, Double)], still: Bool) { stick(still ? corners(points, round: 0, closed: false) : .corners(points, round: 0, closed: false)) }

    /// Something one can look through when it is filled.
    func hole(_ path: Path) { if solid { cut.fill(path, with: .color(.black)) } else { line(path) } }
    func mark(_ path: Path) { if solid { cut.fill(path, with: .color(.black)) } else { context.fill(path, with: ink) } }
    func dot(_ x: Double, _ y: Double, _ size: Double) { mark(Path(ellipseIn: CGRect(x: x - size, y: y - size, width: 2 * size, height: 2 * size))) }
    func ring(_ x: Double, _ y: Double, _ size: Double) { hole(Path(ellipseIn: CGRect(x: x - size, y: y - size, width: 2 * size, height: 2 * size))) }

    /// A page in the air, over the others. `apart` says how clearly its edge stands out from a filled one below.
    func sheet(_ path: Path, apart: Double) {
        cut.fill(path, with: .color(.black))
        guard solid else { return context.stroke(path, with: ink, style: thin) }
        context.fill(path, with: ink)
        var edge = cut
        edge.opacity = apart
        edge.stroke(path, with: .color(.black), style: thin)
    }

    /// Room around something that lies in front of something else.
    func gap(_ path: Path, wide: Double = 4.4) { cut.stroke(path, with: .color(.black), style: StrokeStyle(lineWidth: wide, lineJoin: .round)) }

    func moved(_ x: Double, _ y: Double, _ draw: (Pen) -> Void) {
        var pen = self
        pen.context.translateBy(x: x, y: y)
        draw(pen)
    }

    func turned(_ degrees: Double, around: (Double, Double), _ draw: (Pen) -> Void) {
        var pen = self
        pen.context.translateBy(x: around.0, y: around.1)
        pen.context.rotate(by: .degrees(degrees))
        pen.context.translateBy(x: -around.0, y: -around.1)
        draw(pen)
    }

    func scaled(_ size: Double, around: (Double, Double), _ draw: (Pen) -> Void) { scaled(size, size, around: around, draw) }

    func scaled(_ wide: Double, _ high: Double, around: (Double, Double), _ draw: (Pen) -> Void) {
        var pen = self
        pen.context.translateBy(x: around.0, y: around.1)
        pen.context.scaleBy(x: wide, y: high)
        pen.context.translateBy(x: -around.0, y: -around.1)
        draw(pen)
    }
}

private extension Path {
    static func box(_ left: Double, _ top: Double, _ right: Double, _ bottom: Double, round: Double) -> Path {
        Path(roundedRect: CGRect(x: left, y: top, width: right - left, height: bottom - top), cornerRadius: round, style: .continuous)
    }

    /// A box with other corners above than below.
    static func board(_ left: Double, _ top: Double, _ right: Double, _ bottom: Double, above: Double, below: Double) -> Path {
        UnevenRoundedRectangle(topLeadingRadius: above, bottomLeadingRadius: below, bottomTrailingRadius: below, topTrailingRadius: above, style: .continuous)
            .path(in: CGRect(x: left, y: top, width: right - left, height: bottom - top))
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
