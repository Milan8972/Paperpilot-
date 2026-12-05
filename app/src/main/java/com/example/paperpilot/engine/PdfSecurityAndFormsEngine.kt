package com.example.paperpilot.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.paperpilot.domain.model.FormFieldType
import com.example.paperpilot.domain.model.FormFieldValue
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.example.paperpilot.domain.model.RedactionAuditReport
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Modules 09 (Forms & Signatures) and 10 (Security: AES Encryption, True Verified Redaction, Metadata Scrub).
 */
object PdfSecurityAndFormsEngine {

    suspend fun protectPdf(
        context: Context,
        source: File,
        userPassword: String,
        ownerPassword: String,
        allowPrint: Boolean,
        allowCopy: Boolean,
        allowModify: Boolean,
        scrubMetadata: Boolean = true
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Protect PDF",
        sourceFile = source
    ) {
        if (userPassword.isBlank() && ownerPassword.isBlank()) {
            return@runSafePdfPipeline ProcessingOutcome(false, "Protect PDF", message = "Enter a password before applying protection.")
        }
        val effectiveOwner = ownerPassword.ifBlank { userPassword }
        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_protected")

        PDDocument.load(source).use { doc ->
            if (scrubMetadata) {
                scrubDocumentMetadata(doc)
            }
            val ap = AccessPermission().apply {
                setCanPrint(allowPrint)
                setCanExtractContent(allowCopy)
                setCanModify(allowModify)
                setCanAssembleDocument(allowModify)
            }
            val policy = StandardProtectionPolicy(effectiveOwner, userPassword, ap).apply {
                encryptionKeyLength = 128 // AES-128 compatible across Android PdfBox & viewers
                permissions = ap
            }
            doc.protect(policy)
            doc.save(outFile)
        }

        // Verify password-protected PDF opens with userPassword
        PdfEngineCore.verifyOutputPdf(outFile, userPassword)
        ProcessingOutcome(
            success = true,
            operationName = "Protect PDF",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Encrypted ${outFile.name} with AES-128 password protection.",
            limitations = listOf(
                "Password encryption secures opening the file. Viewer permission flags (print/copy/modify) rely on PDF reader compliance."
            ),
            verified = true
        )
    }

    suspend fun unlockPdf(
        context: Context,
        source: File,
        password: String
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Unlock PDF",
        sourceFile = source
    ) {
        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_unlocked")
        PDDocument.load(source, password).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(outFile)
        }
        PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Unlock PDF",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Unlocked document into ${outFile.name}.",
            verified = true
        )
    }

    suspend fun scrubMetadataOnly(context: Context, source: File): ProcessingOutcome =
        PdfEngineCore.runSafePdfPipeline(context, "Remove Sensitive Metadata", source) {
            val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_clean_meta")
            PDDocument.load(source).use { doc ->
                scrubDocumentMetadata(doc)
                doc.save(outFile)
            }
            PdfEngineCore.verifyOutputPdf(outFile)
            ProcessingOutcome(
                success = true,
                operationName = "Remove Sensitive Metadata",
                outputFile = outFile,
                inputBytes = source.length(),
                outputBytes = outFile.length(),
                message = "Removed Info dictionary fields (Author, Creator, Producer, Subject, Keywords) and XMP metadata.",
                verified = true
            )
        }

    private fun scrubDocumentMetadata(doc: PDDocument) {
        doc.documentInformation = PDDocumentInformation()
        doc.documentCatalog.metadata = null
    }

    /**
     * TRUE PERMANENT REDACTION (Module 10):
     * 1. Strips matching sensitive text directly from PDF content streams (Tj / TJ operators) AND scrubs metadata.
     * 2. If sensitive text remains in complex glyph encodings or if region redaction is requested, rasterizes
     *    affected pages with solid opaque black burn-in boxes so ZERO underlying text/vector tokens survive.
     * 3. Re-opens the saved output PDF with PDFTextStripper and verifies remainingOccurrences == 0.
     */
    suspend fun redactPermanently(
        context: Context,
        source: File,
        sensitiveTerms: List<String>,
        redactBoxPageIndex: Int? = null,
        redactBoxNormalized: FloatArray? = null, // [x, yTop, w, h] in 0..1
        scrubMetadata: Boolean = true
    ): Result<RedactionAuditReport> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        try {
            val cleanTerms = sensitiveTerms.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (cleanTerms.isEmpty() && redactBoxPageIndex == null) {
                return@withContext Result.failure(IllegalArgumentException("Enter sensitive terms or select a redaction region."))
            }
            val err = PdfEngineCore.validateInputPdf(source)
            if (err != null) return@withContext Result.failure(IllegalArgumentException(err))

            val outFile = PdfEngineCore.uniqueOutputFile(
                PdfEngineCore.documentsDir(context),
                "${source.nameWithoutExtension}_redacted"
            )
            var pagesProcessed = 0
            val pagesNeedingRasterBurn = mutableSetOf<Int>()

            // Pass 1: Strip text operators directly in content stream
            PDDocument.load(source).use { doc ->
                pagesProcessed = doc.numberOfPages
                if (scrubMetadata) scrubDocumentMetadata(doc)

                for (pageIdx in 0 until doc.numberOfPages) {
                    val page = doc.getPage(pageIdx)
                    if (cleanTerms.isNotEmpty()) {
                        val parser = PDFStreamParser(page)
                        parser.parse()
                        val tokens = parser.tokens
                        var modified = false
                        for (i in tokens.indices) {
                            val token = tokens[i]
                            if (token is Operator && token.name == "Tj" && i > 0 && tokens[i - 1] is COSString) {
                                val cosStr = tokens[i - 1] as COSString
                                var str = cosStr.string
                                cleanTerms.forEach { term ->
                                    if (str.contains(term, ignoreCase = true)) {
                                        str = str.replace(Regex(Regex.escape(term), RegexOption.IGNORE_CASE), "[REDACTED]")
                                        modified = true
                                    }
                                }
                                if (modified) cosStr.setValue(str.toByteArray(Charsets.ISO_8859_1))
                            } else if (token is Operator && token.name == "TJ" && i > 0 && tokens[i - 1] is COSArray) {
                                val arr = tokens[i - 1] as COSArray
                                for (j in 0 until arr.size()) {
                                    val elem = arr.getObject(j)
                                    if (elem is COSString) {
                                        var str = elem.string
                                        var elemChanged = false
                                        cleanTerms.forEach { term ->
                                            if (str.contains(term, ignoreCase = true)) {
                                                str = str.replace(Regex(Regex.escape(term), RegexOption.IGNORE_CASE), "[REDACTED]")
                                                elemChanged = true
                                                modified = true
                                            }
                                        }
                                        if (elemChanged) elem.setValue(str.toByteArray(Charsets.ISO_8859_1))
                                    }
                                }
                            }
                        }
                        if (modified) {
                            val newStream = PDStream(doc)
                            newStream.createOutputStream().use { out ->
                                ContentStreamWriter(out).writeTokens(tokens)
                            }
                            page.setContents(newStream)
                        }
                    }
                    if (redactBoxPageIndex == pageIdx && redactBoxNormalized != null) {
                        pagesNeedingRasterBurn.add(pageIdx)
                    }
                }
                doc.save(outFile)
            }

            // Pass 2: Verify via PDFTextStripper; if any term survived (e.g. split across TJ kerning or subset font)
            // OR a visual region was selected, burn affected pages cleanly to flattened raster with no text stream.
            if (cleanTerms.isNotEmpty()) {
                PDDocument.load(outFile).use { verifyDoc ->
                    for (i in 0 until verifyDoc.numberOfPages) {
                        val stripper = PDFTextStripper().apply {
                            startPage = i + 1
                            endPage = i + 1
                        }
                        val extracted = stripper.getText(verifyDoc)
                        if (cleanTerms.any { term -> extracted.contains(term, ignoreCase = true) }) {
                            pagesNeedingRasterBurn.add(i)
                        }
                    }
                }
            }

            if (pagesNeedingRasterBurn.isNotEmpty()) {
                val tempFlattened = File(PdfEngineCore.tempWorkDir(context), "redact_flat_${System.nanoTime()}.pdf")
                PDDocument.load(outFile).use { srcDoc ->
                    PDDocument().use { dstDoc ->
                        if (scrubMetadata) scrubDocumentMetadata(dstDoc)
                        for (i in 0 until srcDoc.numberOfPages) {
                            if (i in pagesNeedingRasterBurn) {
                                val rendered = PdfReaderRenderer.renderPageBitmap(outFile, i, targetWidthPx = 1240).getOrNull()
                                if (rendered != null) {
                                    val mutableBmp = rendered.copy(Bitmap.Config.ARGB_8888, true)
                                    rendered.recycle()
                                    if (redactBoxPageIndex == i && redactBoxNormalized != null && redactBoxNormalized.size == 4) {
                                        val c = Canvas(mutableBmp)
                                        val p = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
                                        val left = mutableBmp.width * redactBoxNormalized[0]
                                        val top = mutableBmp.height * redactBoxNormalized[1]
                                        val right = left + mutableBmp.width * redactBoxNormalized[2]
                                        val bottom = top + mutableBmp.height * redactBoxNormalized[3]
                                        c.drawRect(left, top, right, bottom, p)
                                    }
                                    val origBox = srcDoc.getPage(i).mediaBox
                                    val newPage = PDPage(origBox)
                                    dstDoc.addPage(newPage)
                                    val xImg = JPEGFactory.createFromImage(dstDoc, mutableBmp, 0.90f)
                                    mutableBmp.recycle()
                                    PDPageContentStream(dstDoc, newPage).use { cs ->
                                        cs.drawImage(xImg, 0f, 0f, origBox.width, origBox.height)
                                    }
                                } else {
                                    // Fallback if PdfRenderer unavailable (e.g., Robolectric JVM): rebuild clean text-stripped page
                                    val origBox = srcDoc.getPage(i).mediaBox
                                    val cleanPage = PDPage(origBox)
                                    dstDoc.addPage(cleanPage)
                                    val stripper = PDFTextStripper().apply { startPage = i + 1; endPage = i + 1 }
                                    var safeText = stripper.getText(srcDoc)
                                    cleanTerms.forEach { term ->
                                        safeText = safeText.replace(Regex(Regex.escape(term), RegexOption.IGNORE_CASE), "[REDACTED]")
                                    }
                                    PDPageContentStream(dstDoc, cleanPage).use { cs ->
                                        cs.setNonStrokingColor(20, 20, 30)
                                        var y = origBox.height - 54f
                                        safeText.lines().forEach { line ->
                                            if (y > 40f) {
                                                cs.beginText()
                                                cs.setFont(PDType1Font.HELVETICA, 10.5f)
                                                cs.newLineAtOffset(42f, y)
                                                cs.showText(PdfEditorAndAnnotator.sanitizeWinAnsi(line).take(95))
                                                cs.endText()
                                                y -= 14f
                                            }
                                        }
                                    }
                                }
                            } else {
                                dstDoc.importPage(srcDoc.getPage(i))
                            }
                        }
                        dstDoc.save(tempFlattened)
                    }
                }
                tempFlattened.copyTo(outFile, overwrite = true)
                tempFlattened.delete()
            }

            // Pass 3: Mandatory Post-Redaction Verification Audit
            var remaining = 0
            PDDocument.load(outFile).use { finalDoc ->
                val fullText = PDFTextStripper().getText(finalDoc)
                cleanTerms.forEach { term ->
                    val regex = Regex(Regex.escape(term), RegexOption.IGNORE_CASE)
                    remaining += regex.findAll(fullText).count()
                }
            }

            Result.success(
                RedactionAuditReport(
                    targetTerms = cleanTerms,
                    pagesProcessed = pagesProcessed,
                    remainingOccurrences = remaining,
                    metadataScrubbed = scrubMetadata,
                    verifiedClean = remaining == 0,
                    outputFile = outFile
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- MODULE 09: INTERACTIVE FORMS & SIGNATURES ---

    suspend fun readFormFields(context: Context, source: File): Result<List<FormFieldValue>> =
        withContext(Dispatchers.IO) {
            PdfEngineCore.ensureInitialized(context)
            try {
                PDDocument.load(source).use { doc ->
                    val acroForm = doc.documentCatalog.acroForm ?: return@withContext Result.success(emptyList())
                    val list = acroForm.fields.map { field ->
                        val typeLabel = when (field) {
                            is PDCheckBox -> "Checkbox"
                            is PDRadioButton -> "Radio"
                            is PDComboBox -> "Dropdown"
                            is PDSignatureField -> "Signature"
                            else -> "Text"
                        }
                        val opts = when (field) {
                            is PDComboBox -> field.options ?: emptyList()
                            is PDRadioButton -> field.exportValues ?: emptyList()
                            else -> emptyList()
                        }
                        FormFieldValue(
                            fullyQualifiedName = field.fullyQualifiedName,
                            fieldType = typeLabel,
                            value = field.valueAsString.orEmpty(),
                            options = opts,
                            readOnly = field.isReadOnly
                        )
                    }
                    Result.success(list)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun addInteractiveFormField(
        context: Context,
        source: File,
        pageIndex: Int,
        fieldName: String,
        fieldType: FormFieldType,
        xFraction: Float,
        yFractionFromTop: Float,
        dropdownOptions: List<String> = listOf("Option A", "Option B", "Option C")
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Create Form Field",
        sourceFile = source
    ) {
        val safeName = fieldName.trim().ifBlank { "field_${System.currentTimeMillis() % 10000}" }
        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_form")

        PDDocument.load(source).use { doc ->
            val page = doc.getPage(pageIndex.coerceIn(0, doc.numberOfPages - 1))
            val box = page.mediaBox
            val acroForm = doc.documentCatalog.acroForm ?: PDAcroForm(doc).also { form ->
                val res = PDResources()
                res.put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA)
                form.defaultResources = res
                form.defaultAppearance = "/Helv 11 Tf 0 g"
                doc.documentCatalog.acroForm = form
            }

            val x = box.width * xFraction.coerceIn(0.06f, 0.72f)
            val y = box.height * (1f - yFractionFromTop.coerceIn(0.08f, 0.90f)) - 24f

            // Draw field label above widget
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.setNonStrokingColor(23, 17, 63)
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 9.5f)
                cs.newLineAtOffset(x, y + 28f)
                cs.showText(PdfEditorAndAnnotator.sanitizeWinAnsi(safeName))
                cs.endText()
                cs.setStrokingColor(81, 70, 199)
                cs.setLineWidth(0.9f)
                val w = if (fieldType == FormFieldType.CHECKBOX) 18f else 185f
                val h = if (fieldType == FormFieldType.SIGNATURE) 42f else 22f
                cs.addRect(x, y, w, h)
                cs.stroke()
            }

            when (fieldType) {
                FormFieldType.TEXT, FormFieldType.DATE -> {
                    val textField = PDTextField(acroForm).apply {
                        partialName = safeName
                        defaultAppearance = "/Helv 11 Tf 0 g"
                        if (fieldType == FormFieldType.DATE) {
                            value = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        }
                    }
                    val widget: PDAnnotationWidget = textField.widgets[0]
                    widget.rectangle = PDRectangle(x, y, 185f, 22f)
                    widget.page = page
                    page.annotations.add(widget)
                    acroForm.fields.add(textField)
                }
                FormFieldType.CHECKBOX -> {
                    val cb = PDCheckBox(acroForm).apply {
                        partialName = safeName
                    }
                    val widget = cb.widgets[0]
                    widget.rectangle = PDRectangle(x, y, 18f, 18f)
                    widget.page = page
                    page.annotations.add(widget)
                    acroForm.fields.add(cb)
                }
                FormFieldType.DROPDOWN -> {
                    val combo = PDComboBox(acroForm).apply {
                        partialName = safeName
                        defaultAppearance = "/Helv 11 Tf 0 g"
                        options = dropdownOptions
                    }
                    val widget = combo.widgets[0]
                    widget.rectangle = PDRectangle(x, y, 185f, 22f)
                    widget.page = page
                    page.annotations.add(widget)
                    acroForm.fields.add(combo)
                }
                FormFieldType.RADIO -> {
                    val radio = PDRadioButton(acroForm).apply {
                        partialName = safeName
                        exportValues = listOf("Yes", "No")
                    }
                    val w1 = PDAnnotationWidget(COSDictionary()).apply {
                        rectangle = PDRectangle(x, y, 16f, 16f)
                        this.page = page
                    }
                    val w2 = PDAnnotationWidget(COSDictionary()).apply {
                        rectangle = PDRectangle(x + 48f, y, 16f, 16f)
                        this.page = page
                    }
                    radio.widgets = listOf(w1, w2)
                    page.annotations.addAll(listOf(w1, w2))
                    acroForm.fields.add(radio)
                }
                FormFieldType.SIGNATURE -> {
                    val sigField = PDSignatureField(acroForm).apply {
                        partialName = safeName
                    }
                    val widget = sigField.widgets[0]
                    widget.rectangle = PDRectangle(x, y, 185f, 42f)
                    widget.page = page
                    page.annotations.add(widget)
                    acroForm.fields.add(sigField)
                }
            }
            doc.save(outFile)
        }
        PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Create Form Field",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Added interactive ${fieldType.label} '$safeName' to page ${pageIndex + 1}.",
            verified = true
        )
    }

    suspend fun fillFormAndSign(
        context: Context,
        source: File,
        fieldValues: Map<String, String>,
        signatureBitmap: Bitmap? = null,
        signerName: String = "",
        initials: String = "",
        includeDate: Boolean = true,
        signPageIndex: Int = 0
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Fill & Sign PDF",
        sourceFile = source
    ) {
        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_signed")
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).format(Date())
        val sourceDigest = PdfEngineCore.sha256Short(source)

        PDDocument.load(source).use { doc ->
            val acroForm = doc.documentCatalog.acroForm
            if (acroForm != null) {
                fieldValues.forEach { (name, value) ->
                    val field = acroForm.getField(name)
                    runCatching {
                        when (field) {
                            is PDCheckBox -> if (value.equals("true", true) || value.equals("yes", true)) field.check() else field.unCheck()
                            is PDTextField -> field.value = value
                            is PDComboBox -> field.setValue(value)
                            else -> field?.setValue(value)
                        }
                    }
                }
            }

            if (signatureBitmap != null || signerName.isNotBlank() || initials.isNotBlank()) {
                val page = doc.getPage(signPageIndex.coerceIn(0, doc.numberOfPages - 1))
                val box = page.mediaBox
                val x = 42f
                val y = 52f

                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    if (signatureBitmap != null) {
                        val sigImg = LosslessFactory.createFromImage(doc, signatureBitmap)
                        cs.drawImage(sigImg, x, y + 20f, 155f, 52f)
                    }
                    cs.setStrokingColor(81, 70, 199)
                    cs.setLineWidth(1f)
                    cs.moveTo(x, y + 18f)
                    cs.lineTo(x + 210f, y + 18f)
                    cs.stroke()

                    cs.setNonStrokingColor(23, 17, 63)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 9f)
                    cs.newLineAtOffset(x, y + 6f)
                    val metaLine = buildString {
                        if (signerName.isNotBlank()) append("Signed by ${PdfEditorAndAnnotator.sanitizeWinAnsi(signerName)}")
                        if (initials.isNotBlank()) append(" (${PdfEditorAndAnnotator.sanitizeWinAnsi(initials)})")
                        if (includeDate) append("  |  $timestamp")
                    }.ifBlank { "Signed via PaperPilot  |  $timestamp" }
                    cs.showText(metaLine)
                    cs.endText()

                    cs.setNonStrokingColor(90, 96, 122)
                    cs.beginText()
                    cs.setFont(PDType1Font.COURIER, 7.5f)
                    cs.newLineAtOffset(x, y - 6f)
                    cs.showText("PaperPilot Audit Digest (SHA-256): $sourceDigest")
                    cs.endText()
                }

                // Store audit trail metadata in Document Info
                doc.documentInformation.setCustomMetadataValue("PaperPilotSignedBy", signerName.ifBlank { "Local Signer" })
                doc.documentInformation.setCustomMetadataValue("PaperPilotSignedAt", timestamp)
                doc.documentInformation.setCustomMetadataValue("PaperPilotSourceSha256", sourceDigest)
            }
            doc.save(outFile)
        }
        PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Fill & Sign PDF",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Saved filled & signed PDF (${outFile.name}) with SHA-256 audit metadata.",
            limitations = listOf(
                "Visual signatures include an embedded SHA-256 audit digest. Qualified CA X.509 PKCS#7 hardware-token signing requires importing a user PKCS#12 (.p12) certificate."
            ),
            verified = true
        )
    }
}
