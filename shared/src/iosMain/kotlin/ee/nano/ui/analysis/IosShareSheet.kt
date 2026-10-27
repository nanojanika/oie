package ee.nano.ui.analysis

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.useContents
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.UIKit.UIActivityItemSourceProtocol
import platform.UIKit.UIActivityType
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIPopoverArrowDirectionDown
import platform.UIKit.UIPopoverPresentationController
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.darwin.NSObject

internal object IosShareSheet {

    @OptIn(ExperimentalNativeApi::class)
    fun present(host: UIViewController, fileUrl: String, subject: String?, onFinished: ((ShareSheetFinish) -> Unit)? = null): Boolean {
        val url = NSURL.URLWithString(fileUrl)?.takeIf { it.isFileURL() } ?: return false
        val presenter = topPresented(host)
        val sheet = UIActivityViewController(activityItems = listOf(CsvActivityItem(url, subject)), applicationActivities = null)
        val shown = WeakReference(sheet)
        sheet.completionWithItemsHandler = { activityType, completed, _, error ->
            val stillShown = shown.get()?.let { it.viewIfLoaded?.window != null && !it.isBeingDismissed() } ?: false
            onFinished?.invoke(
                ShareSheetFinish(completed = completed, activityChosen = activityType != null, failed = error != null, sheetStillShown = stillShown)
            )
        }
        sheet.popoverPresentationController?.let { anchor(it, presenter.view) }
        presenter.presentViewController(sheet, animated = true, completion = null)
        return true
    }

    private fun topPresented(host: UIViewController): UIViewController {
        var top = host
        while (true) {
            val next = top.presentedViewController ?: return top
            if (next.isBeingDismissed()) return top
            top = next
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun anchor(popover: UIPopoverPresentationController, view: UIView) {
        val width = view.bounds.useContents { size.width }
        val height = view.bounds.useContents { size.height }
        val bottomInset = view.safeAreaInsets.useContents { bottom }
        popover.sourceView = view
        popover.sourceRect = CGRectMake(width / 2, height - bottomInset, 0.0, 0.0)
        popover.permittedArrowDirections = UIPopoverArrowDirectionDown
    }
}

private class CsvActivityItem(private val url: NSURL, private val subject: String?) : NSObject(), UIActivityItemSourceProtocol {

    override fun activityViewControllerPlaceholderItem(activityViewController: UIActivityViewController): Any = url

    @ObjCSignatureOverride
    override fun activityViewController(activityViewController: UIActivityViewController, itemForActivityType: UIActivityType): Any? = url

    @ObjCSignatureOverride
    override fun activityViewController(activityViewController: UIActivityViewController, subjectForActivityType: UIActivityType): String = subject.orEmpty()
}
