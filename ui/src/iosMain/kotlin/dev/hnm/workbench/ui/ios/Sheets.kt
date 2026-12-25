@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.hnm.workbench.ui.ios

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject

/** The system's own sheets: choose a file, save one, share one. */
internal object Sheets {
    // The picker holds its delegate weakly, so somebody has to keep it while the sheet is up.
    private var delegate: NSObject? = null

    fun open(types: List<UTType>, onPicked: (NSURL) -> Unit) {
        // As a copy: the app never keeps a hold on the original.
        show(UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true), onPicked)
    }

    fun save(name: String, bytes: ByteArray, onSaved: () -> Unit) {
        val file = temporary(name, bytes)
        show(UIDocumentPickerViewController(forExportingURLs = listOf(file), asCopy = true)) { onSaved() }
    }

    private fun show(picker: UIDocumentPickerViewController, onPicked: (NSURL) -> Unit) {
        val listener = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                delegate = null
                (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let(onPicked)
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { delegate = null }
        }
        delegate = listener
        picker.delegate = listener
        front().presentViewController(picker, animated = true, completion = null)
    }

    /** As a file, so that Mail, AirDrop and Files keep its name and type. */
    fun share(name: String, bytes: ByteArray) {
        val sheet = UIActivityViewController(activityItems = listOf(temporary(name, bytes)), applicationActivities = null)
        val from = front()
        // On an iPad this is a popover and needs somewhere to point.
        sheet.popoverPresentationController?.let { popover ->
            popover.sourceView = from.view
            from.view.bounds.useContents { popover.sourceRect = CGRectMake(size.width / 2, size.height - 80, 1.0, 1.0) }
        }
        from.presentViewController(sheet, animated = true, completion = null)
    }

    private fun temporary(name: String, bytes: ByteArray): NSURL {
        val folder = NSTemporaryDirectory() + "share"
        val files = NSFileManager.defaultManager
        files.removeItemAtPath(folder, null) // What the last sheet used.
        cocoa { files.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = it) }
        return NSURL.fileURLWithPath("$folder/$name").also { check(bytes.toNSData().writeToURL(it, atomically = true)) { "no room for the file" } }
    }

    private fun front(): UIViewController {
        val windows = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>()
            .flatMap { it.windows.filterIsInstance<UIWindow>() }
        var top = checkNotNull((windows.firstOrNull { it.isKeyWindow() } ?: windows.firstOrNull())?.rootViewController) { "no window" }
        while (true) top = top.presentedViewController ?: return top
    }
}
