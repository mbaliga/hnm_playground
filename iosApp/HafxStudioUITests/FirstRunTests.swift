import XCTest

/// Walks through the app on a simulator the way a person would on the first day. Each run needs a fresh
/// install (CI removes the app first), because it checks what a newcomer sees.
final class FirstRunTests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() {
        continueAfterFailure = false
    }

    override func record(_ issue: XCTIssue) {
        // What was on screen says more than the line that failed.
        print("ON SCREEN\n" + app.debugDescription.prefix(6000))
        shoot("failed-" + name.filter { $0.isLetter || $0.isNumber })
        super.record(issue)
    }

    func test1_DescribeSaveAndComeBack() {
        app.launch()
        XCTAssertTrue(element("Or start from").waitForExistence(timeout: 60), "a first run opens on Make")
        shoot("1-make")

        let prompt = app.textFields.firstMatch.exists ? app.textFields.firstMatch : app.textViews.firstMatch
        prompt.tap()
        prompt.typeText("rain on a tin roof")
        shoot("2-typing")
        element("Generate").tap()
        XCTAssertTrue(element("Refine or export").waitForExistence(timeout: 20))
        shoot("3-made")
        element("Save").tap()
        XCTAssertTrue(beginning("Saved ").waitForExistence(timeout: 10))

        app.terminate()
        app.launch()
        XCTAssertTrue(element("Yours").waitForExistence(timeout: 60), "someone with an effect comes back to Feel")
        XCTAssertTrue(element("More").waitForExistence(timeout: 10))
        shoot("4-feel")
    }

    func test2_DrawWithAFinger() {
        launch(until: "Make")
        element("Make").tap()
        beginning("Touch").tap()
        let pad = beginning("Touch pad")
        XCTAssertTrue(pad.waitForExistence(timeout: 20))
        let from = pad.coordinate(withNormalizedOffset: CGVector(dx: 0.15, dy: 0.85))
        let to = pad.coordinate(withNormalizedOffset: CGVector(dx: 0.85, dy: 0.15))
        from.press(forDuration: 0.05, thenDragTo: to)
        XCTAssertTrue(element("Drawn").waitForExistence(timeout: 20))
        shoot("5-touch")
    }

    func test3_EditorExportAndShare() {
        launch(until: "Make")
        element("Make").tap()
        beginning("Touch").tap()
        let pad = beginning("Touch pad")
        XCTAssertTrue(pad.waitForExistence(timeout: 20))
        pad.coordinate(withNormalizedOffset: CGVector(dx: 0.7, dy: 0.3)).tap()
        XCTAssertTrue(element("Refine or export").waitForExistence(timeout: 20))
        element("Refine or export").tap()
        XCTAssertTrue(element("Timeline").waitForExistence(timeout: 20))
        shoot("6-editor")

        let share = element("Share")
        for _ in 0..<25 where !(share.exists && share.isHittable) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.8)).press(forDuration: 0.02, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.2)))
        }
        shoot("7-export")
        share.tap()
        // The system's sheet names the file, which proves it arrived as an .ahap and not as text.
        XCTAssertTrue(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] 'drawn'")).firstMatch.waitForExistence(timeout: 30))
        shoot("8-share")
    }

    func test4_Device() {
        launch(until: "Device")
        element("Device").tap()
        XCTAssertTrue(beginning("Playback").waitForExistence(timeout: 20))
        shoot("9-device")
    }

    /// The system calls the app launched before its first screen is drawn, which takes a slow simulator seconds.
    private func launch(until label: String) {
        app.launch()
        XCTAssertTrue(element(label).waitForExistence(timeout: 60), "the first screen shows \(label)")
    }

    private func element(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }

    private func beginning(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", label)).firstMatch
    }

    private func shoot(_ name: String) {
        guard let folder = ProcessInfo.processInfo.environment["HAFX_PICTURES"] else { return }
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: folder).appendingPathComponent(name + ".png"))
    }
}
