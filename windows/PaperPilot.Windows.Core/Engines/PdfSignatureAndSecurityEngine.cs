using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Security.Cryptography.Pkcs;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using PaperPilot.Windows.Models;
using PdfSharpCore.Drawing;
using PdfSharpCore.Pdf;
using PdfSharpCore.Pdf.IO;
using PdfPigDocument = UglyToad.PdfPig.PdfDocument;

namespace PaperPilot.Windows.Engines;

/// <summary>
/// Handles visual image/drawn/typed signature placement (PNG/JPG with transparency, crop, resize, rotate),
/// genuine X.509 certificate-based cryptographic digital signatures (PFX/P12 and Windows Certificate Store)
/// with tamper verification, authorized PDF password unlocking, and PDF metadata editing.
/// </summary>
public sealed class PdfSignatureAndSecurityEngine
{
    private const string CryptoSigKey = "/PaperPilotDigitalSignature";
    private const long MaxSignatureImageBytes = 20L * 1024 * 1024; // 20 MB guard

    private static readonly HashSet<string> AllowedImageExtensions = new(StringComparer.OrdinalIgnoreCase)
    {
        ".png", ".jpg", ".jpeg", ".bmp"
    };

    private sealed record EmbeddedCryptoSignaturePayload(
        string SchemaVersion,
        string SignerSubject,
        string Issuer,
        string Thumbprint,
        DateTimeOffset SignedAtUtc,
        string Reason,
        string Location,
        string DocumentDigestSha256Hex,
        string CmsSignatureBase64);

    public IReadOnlyList<InstalledCertificateItem> ListInstalledUserCertificates()
    {
        var results = new List<InstalledCertificateItem>();
        try
        {
            using var store = new X509Store(StoreName.My, StoreLocation.CurrentUser);
            store.Open(OpenFlags.ReadOnly | OpenFlags.OpenExistingOnly);
            foreach (var cert in store.Certificates)
            {
                if (!cert.HasPrivateKey) continue;
                results.Add(new InstalledCertificateItem(
                    Thumbprint: cert.Thumbprint ?? string.Empty,
                    SubjectName: cert.GetNameInfo(X509NameType.SimpleName, false) ?? cert.Subject,
                    IssuerName: cert.GetNameInfo(X509NameType.SimpleName, true) ?? cert.Issuer,
                    NotBefore: new DateTimeOffset(cert.NotBefore.ToUniversalTime()),
                    NotAfter: new DateTimeOffset(cert.NotAfter.ToUniversalTime()),
                    HasPrivateKey: cert.HasPrivateKey));
            }
        }
        catch
        {
            // On non-Windows hosts or restricted accounts, store may be empty; return empty gracefully.
        }
        return results.OrderByDescending(c => c.NotAfter).ToList();
    }

    public Task<PdfOperationResult> PlaceVisualSignatureAsync(
        string sourcePath, SignaturePlacementRequest request, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            WindowsFontResolver.EnsureRegistered();

            bool hasImage = !string.IsNullOrWhiteSpace(request.ImagePath);
            if (hasImage)
            {
                if (!File.Exists(request.ImagePath!))
                    return new PdfOperationResult(false, "Place Signature", "Selected signature image file no longer exists.");

                string ext = Path.GetExtension(request.ImagePath!);
                if (!AllowedImageExtensions.Contains(ext))
                    return new PdfOperationResult(false, "Place Signature", $"Unsupported signature image format '{ext}'. Use PNG, JPG, JPEG, or BMP.");

                var imgInfo = new FileInfo(request.ImagePath!);
                if (imgInfo.Length == 0 || imgInfo.Length > MaxSignatureImageBytes)
                    return new PdfOperationResult(false, "Place Signature", "Signature image must be non-empty and smaller than 20 MB.");
            }
            else if (string.IsNullOrWhiteSpace(request.SignerName))
            {
                return new PdfOperationResult(false, "Place Signature", "Provide a signature image or enter a signer name.");
            }

            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);
            int pageIdx = Math.Clamp(request.PageNumber - 1, 0, doc.PageCount - 1);
            var page = doc.Pages[pageIdx];

            double w = Math.Clamp(request.WidthPt, 32.0, page.Width.Point - 16.0);
            double h = Math.Clamp(request.HeightPt, 20.0, page.Height.Point - 16.0);
            double x = Math.Clamp(request.XPt, 8.0, Math.Max(8.0, page.Width.Point - w - 8.0));
            double y = Math.Clamp(request.YPt, 8.0, Math.Max(8.0, page.Height.Point - h - 8.0));

            using (var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append))
            {
                var state = gfx.Save();
                try
                {
                    if (Math.Abs(request.RotationDegrees) > 0.05)
                    {
                        gfx.TranslateTransform(x + w / 2.0, y + h / 2.0);
                        gfx.RotateTransform(request.RotationDegrees);
                        gfx.TranslateTransform(-(x + w / 2.0), -(y + h / 2.0));
                    }

                    double sigAreaH = request.IncludeDateStamp ? Math.Max(18.0, h - 14.0) : h;

                    if (hasImage)
                    {
                        byte[] imgBytes = File.ReadAllBytes(request.ImagePath!);
                        using var ximg = XImage.FromStream(() => new MemoryStream(imgBytes));

                        double cropL = Math.Clamp(request.CropLeftFraction, 0.0, 0.45);
                        double cropT = Math.Clamp(request.CropTopFraction, 0.0, 0.45);
                        double cropR = Math.Clamp(request.CropRightFraction, 0.0, 0.45);
                        double cropB = Math.Clamp(request.CropBottomFraction, 0.0, 0.45);

                        double visibleFracW = Math.Max(0.1, 1.0 - cropL - cropR);
                        double visibleFracH = Math.Max(0.1, 1.0 - cropT - cropB);

                        var clipState = gfx.Save();
                        gfx.IntersectClip(new XRect(x, y, w, sigAreaH));

                        double fullDrawW = w / visibleFracW;
                        double fullDrawH = sigAreaH / visibleFracH;
                        double imgAspect = (double)ximg.PixelWidth / Math.Max(1, ximg.PixelHeight);
                        double targetAspect = fullDrawW / Math.Max(1.0, fullDrawH);
                        if (imgAspect > targetAspect)
                            fullDrawH = fullDrawW / imgAspect;
                        else
                            fullDrawW = fullDrawH * imgAspect;

                        double drawX = x - cropL * fullDrawW + Math.Max(0, (w - fullDrawW * visibleFracW) / 2.0);
                        double drawY = y - cropT * fullDrawH + Math.Max(0, (sigAreaH - fullDrawH * visibleFracH) / 2.0);
                        gfx.DrawImage(ximg, drawX, drawY, fullDrawW, fullDrawH);
                        gfx.Restore(clipState);
                    }
                    else
                    {
                        var inkColor = PdfColorHelpers.ParseHexColor(request.ColorHex, request.Opacity, XColor.FromArgb(255, 15, 23, 42));
                        double fontSize = Math.Clamp(sigAreaH * 0.56, 14.0, 42.0);
                        var scriptFont = new XFont(string.IsNullOrWhiteSpace(request.FontFamily) ? "Segoe Script" : request.FontFamily, fontSize, XFontStyle.Italic);
                        gfx.DrawString(request.SignerName.Trim(), scriptFont, new XSolidBrush(inkColor), new XPoint(x + 4, y + sigAreaH * 0.78));
                        gfx.DrawLine(new XPen(inkColor, 0.9), x, y + sigAreaH - 1, x + w, y + sigAreaH - 1);
                    }

                    if (request.IncludeDateStamp)
                    {
                        var captionFont = new XFont("Segoe UI", 8.0, XFontStyle.Regular);
                        var captionBrush = new XSolidBrush(PdfColorHelpers.ParseHexColor("#334155", request.Opacity));
                        string label = string.IsNullOrWhiteSpace(request.SignerName)
                            ? $"Visual signature • {DateTime.Now:yyyy-MM-dd HH:mm}"
                            : $"Signed by {request.SignerName.Trim()} • {DateTime.Now:yyyy-MM-dd HH:mm}";
                        gfx.DrawString(label, captionFont, captionBrush, new XPoint(x, y + sigAreaH + 10));
                    }
                }
                finally
                {
                    gfx.Restore(state);
                }
            }

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            string kindNote = hasImage ? "uploaded/drawn image signature" : "typed visual signature";
            return new PdfOperationResult(
                true,
                "Place Visual Signature",
                $"Placed {kindNote} on page {pageIdx + 1}. (Note: visual signatures are appearance marks — use Digital Certificate Signing for cryptographic verification.)",
                outputPath,
                before,
                after,
                true);
        }, ct);

    public Task<PdfOperationResult> SignWithCertificateAsync(
        string sourcePath, DigitalSignatureRequest request, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            WindowsFontResolver.EnsureRegistered();

            using X509Certificate2? cert = LoadSigningCertificate(request, out string loadError);
            if (cert is null)
                return new PdfOperationResult(false, "Digital Certificate Signature", loadError);

            if (!cert.HasPrivateKey)
                return new PdfOperationResult(false, "Digital Certificate Signature", "Selected certificate does not contain a private key required for signing.");

            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            int pageIdx = Math.Clamp(request.PageNumber - 1, 0, doc.PageCount - 1);
            var page = doc.Pages[pageIdx];
            string subject = cert.GetNameInfo(X509NameType.SimpleName, false) ?? cert.Subject;
            string issuer = cert.GetNameInfo(X509NameType.SimpleName, true) ?? cert.Issuer;
            var signedAt = DateTimeOffset.UtcNow;

            if (request.IncludeVisibleAppearance)
            {
                using var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append);
                double w = Math.Clamp(request.WidthPt, 180.0, page.Width.Point - 24.0);
                double h = Math.Clamp(request.HeightPt, 58.0, 120.0);
                double x = Math.Clamp(request.XPt, 12.0, Math.Max(12.0, page.Width.Point - w - 12.0));
                double y = Math.Clamp(request.YPt, 12.0, Math.Max(12.0, page.Height.Point - h - 12.0));

                var rect = new XRect(x, y, w, h);
                gfx.DrawRoundedRectangle(
                    new XPen(XColor.FromArgb(255, 22, 119, 242), 1.4),
                    new XSolidBrush(XColor.FromArgb(238, 240, 247, 255)),
                    rect,
                    new XSize(8, 8));

                var titleFont = new XFont("Segoe UI", 9.5, XFontStyle.Bold);
                var bodyFont = new XFont("Segoe UI", 8.0, XFontStyle.Regular);
                gfx.DrawString("DIGITALLY SIGNED (X.509 PKCS#7)", titleFont, new XSolidBrush(XColor.FromArgb(255, 15, 76, 178)), new XPoint(x + 10, y + 16));
                gfx.DrawString($"Signer: {subject}", bodyFont, XBrushes.Black, new XPoint(x + 10, y + 30));
                gfx.DrawString($"Issuer: {issuer}", bodyFont, XBrushes.DarkSlateGray, new XPoint(x + 10, y + 42));
                gfx.DrawString($"Reason: {request.Reason} | UTC: {signedAt:yyyy-MM-dd HH:mm:ss}Z", bodyFont, XBrushes.DarkSlateGray, new XPoint(x + 10, y + 54));
                gfx.DrawString($"Thumbprint: {cert.Thumbprint}", new XFont("Consolas", 7.0, XFontStyle.Regular), XBrushes.DimGray, new XPoint(x + 10, y + 65));
            }

            // Normalize content streams through a save/reopen cycle so the canonical SHA-256 digest
            // matches identically after the signed PDF is written to disk and reopened for verification.
            using var preSave = new MemoryStream();
            doc.Save(preSave, closeStream: false);
            preSave.Position = 0;
            using var normalizedDoc = PdfReader.Open(preSave, PdfDocumentOpenMode.Modify);

            byte[] contentDigest = ComputeCanonicalDocumentDigest(normalizedDoc);
            string digestHex = Convert.ToHexString(contentDigest);

            // Compute real RFC 5652 CMS/PKCS#7 cryptographic signature over the canonical content digest
            var contentInfo = new ContentInfo(contentDigest);
            var signedCms = new SignedCms(contentInfo, detached: false);
            var signer = new CmsSigner(SubjectIdentifierType.IssuerAndSerialNumber, cert)
            {
                DigestAlgorithm = new Oid("2.16.840.1.101.3.4.2.1"), // SHA-256
                IncludeOption = X509IncludeOption.EndCertOnly
            };
            signedCms.ComputeSignature(signer);
            byte[] cmsBytes = signedCms.Encode();

            var payload = new EmbeddedCryptoSignaturePayload(
                SchemaVersion: "PaperPilot.PKI.v1",
                SignerSubject: subject,
                Issuer: issuer,
                Thumbprint: cert.Thumbprint ?? string.Empty,
                SignedAtUtc: signedAt,
                Reason: request.Reason,
                Location: request.Location,
                DocumentDigestSha256Hex: digestHex,
                CmsSignatureBase64: Convert.ToBase64String(cmsBytes));

            string jsonPayload = JsonSerializer.Serialize(payload);
            normalizedDoc.Internals.Catalog.Elements[CryptoSigKey] = new PdfString(jsonPayload);
            normalizedDoc.Info.Elements["/PaperPilotDigitalSigner"] = new PdfString($"{subject} ({cert.Thumbprint})");

            PdfEngineIo.SaveDocumentAtomically(normalizedDoc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Digital Certificate Signature",
                $"Cryptographically signed with X.509 certificate '{subject}' (SHA-256 CMS/PKCS#7). Verification enabled.",
                outputPath,
                before,
                after,
                true);
        }, ct);

    public Task<DigitalSignatureVerificationResult> VerifyDigitalSignaturesAsync(
        string sourcePath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (!File.Exists(sourcePath))
            {
                return new DigitalSignatureVerificationResult(
                    false, false, false, string.Empty, string.Empty, string.Empty, null, string.Empty, string.Empty,
                    "File not found.");
            }

            using var doc = PdfEngineIo.OpenForModification(sourcePath);
            if (!doc.Internals.Catalog.Elements.ContainsKey(CryptoSigKey))
            {
                return new DigitalSignatureVerificationResult(
                    HasCryptographicSignature: false,
                    IsSignatureValid: false,
                    IsDocumentUnmodified: false,
                    SignerSubject: string.Empty,
                    Issuer: string.Empty,
                    CertificateThumbprint: string.Empty,
                    SignedAtUtc: null,
                    Reason: string.Empty,
                    Location: string.Empty,
                    StatusSummary: "No cryptographic certificate signature found in this PDF. (Visual image/drawn signatures are appearance marks and are not cryptographically verified.)");
            }

            string rawJson = doc.Internals.Catalog.Elements.GetString(CryptoSigKey);
            var payload = JsonSerializer.Deserialize<EmbeddedCryptoSignaturePayload>(rawJson);
            if (payload is null || string.IsNullOrWhiteSpace(payload.CmsSignatureBase64))
            {
                return new DigitalSignatureVerificationResult(
                    true, false, false, string.Empty, string.Empty, string.Empty, null, string.Empty, string.Empty,
                    "Digital signature metadata is corrupted or unreadable.");
            }

            byte[] currentDigest = ComputeCanonicalDocumentDigest(doc);
            string currentDigestHex = Convert.ToHexString(currentDigest);
            bool unmodified = string.Equals(currentDigestHex, payload.DocumentDigestSha256Hex, StringComparison.OrdinalIgnoreCase);

            bool cryptoValid = false;
            string verifyNote;
            try
            {
                byte[] cmsBytes = Convert.FromBase64String(payload.CmsSignatureBase64);
                var cms = new SignedCms();
                cms.Decode(cmsBytes);
                // Verify cryptographic signature integrity (self-signed & enterprise certs supported offline)
                cms.CheckSignature(verifySignatureOnly: true);
                bool digestMatchesSignedBytes = cms.ContentInfo.Content.SequenceEqual(currentDigest);
                cryptoValid = digestMatchesSignedBytes;
                verifyNote = (cryptoValid, unmodified) switch
                {
                    (true, true) => $"VALID CRYPTOGRAPHIC SIGNATURE — Signed by '{payload.SignerSubject}' ({payload.SignedAtUtc:yyyy-MM-dd HH:mm} UTC). Document content is unmodified since signing.",
                    (false, false) or (true, false) => $"SIGNATURE INVALID / DOCUMENT MODIFIED — Page content changed after '{payload.SignerSubject}' signed this PDF.",
                    _ => "Cryptographic digest mismatch detected."
                };
            }
            catch (Exception ex)
            {
                cryptoValid = false;
                verifyNote = $"Cryptographic verification failed: {ex.Message}";
            }

            return new DigitalSignatureVerificationResult(
                HasCryptographicSignature: true,
                IsSignatureValid: cryptoValid && unmodified,
                IsDocumentUnmodified: unmodified,
                SignerSubject: payload.SignerSubject,
                Issuer: payload.Issuer,
                CertificateThumbprint: payload.Thumbprint,
                SignedAtUtc: payload.SignedAtUtc,
                Reason: payload.Reason,
                Location: payload.Location,
                StatusSummary: verifyNote);
        }, ct);

    public Task<PdfOperationResult> UnlockPdfAsync(
        string sourcePath, string password, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (string.IsNullOrEmpty(password))
                return new PdfOperationResult(false, "Unlock PDF", "Enter the authorized password to remove encryption.");

            long before = new FileInfo(sourcePath).Length;
            try
            {
                using var input = PdfEngineIo.OpenForImport(sourcePath, password);
                using var output = new PdfDocument();
                output.Info.Title = input.Info.Title;
                output.Info.Author = input.Info.Author;
                output.Info.Subject = input.Info.Subject;
                output.Info.Keywords = input.Info.Keywords;
                output.Info.Creator = "PaperPilot";

                for (int i = 0; i < input.PageCount; i++)
                {
                    ct.ThrowIfCancellationRequested();
                    output.AddPage(input.Pages[i]);
                }

                PdfEngineIo.SaveDocumentAtomically(output, outputPath);
                long after = new FileInfo(outputPath).Length;
                return new PdfOperationResult(
                    true,
                    "Unlock PDF",
                    $"Unlocked PDF ({output.PageCount} page(s)) using authorized password.",
                    outputPath,
                    before,
                    after,
                    true);
            }
            catch (PdfReaderException ex)
            {
                return new PdfOperationResult(false, "Unlock PDF", $"Unable to unlock PDF (check password): {ex.Message}");
            }
        }, ct);

    public Task<DocumentMetadataModel> ReadMetadataAsync(string sourcePath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            using var doc = PdfEngineIo.OpenForModification(sourcePath);
            return new DocumentMetadataModel(
                Title: doc.Info.Title ?? string.Empty,
                Author: doc.Info.Author ?? string.Empty,
                Subject: doc.Info.Subject ?? string.Empty,
                Keywords: doc.Info.Keywords ?? string.Empty,
                Creator: doc.Info.Creator ?? string.Empty,
                Producer: doc.Info.Producer ?? string.Empty);
        }, ct);

    public Task<PdfOperationResult> UpdateMetadataAsync(
        string sourcePath, DocumentMetadataModel metadata, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);
            doc.Info.Title = metadata.Title ?? string.Empty;
            doc.Info.Author = metadata.Author ?? string.Empty;
            doc.Info.Subject = metadata.Subject ?? string.Empty;
            doc.Info.Keywords = metadata.Keywords ?? string.Empty;
            doc.Info.Creator = string.IsNullOrWhiteSpace(metadata.Creator) ? "PaperPilot" : metadata.Creator;

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Update Metadata",
                $"Updated document metadata (Title: '{doc.Info.Title}', Author: '{doc.Info.Author}').",
                outputPath,
                before,
                after,
                true);
        }, ct);

    private static X509Certificate2? LoadSigningCertificate(DigitalSignatureRequest request, out string error)
    {
        error = string.Empty;
        if (!string.IsNullOrWhiteSpace(request.PfxPath))
        {
            if (!File.Exists(request.PfxPath))
            {
                error = $"Certificate file not found: {request.PfxPath}";
                return null;
            }
            try
            {
                return new X509Certificate2(request.PfxPath, request.PfxPassword ?? string.Empty, X509KeyStorageFlags.DefaultKeySet);
            }
            catch (Exception ex)
            {
                error = $"Failed to open .pfx/.p12 certificate (verify password): {ex.Message}";
                return null;
            }
        }

        if (!string.IsNullOrWhiteSpace(request.WindowsStoreThumbprint))
        {
            try
            {
                using var store = new X509Store(StoreName.My, StoreLocation.CurrentUser);
                store.Open(OpenFlags.ReadOnly | OpenFlags.OpenExistingOnly);
                var matches = store.Certificates.Find(X509FindType.FindByThumbprint, request.WindowsStoreThumbprint.Trim(), validOnly: false);
                if (matches.Count > 0)
                    return new X509Certificate2(matches[0]);
                error = "Selected Windows certificate could not be found in CurrentUser\\My store.";
                return null;
            }
            catch (Exception ex)
            {
                error = $"Unable to read Windows Certificate Store: {ex.Message}";
                return null;
            }
        }

        error = "Select a .pfx/.p12 certificate file or an installed Windows certificate.";
        return null;
    }

    private static byte[] ComputeCanonicalDocumentDigest(PdfDocument doc)
    {
        using var sha = SHA256.Create();
        using var ms = new MemoryStream();
        using (var bw = new BinaryWriter(ms, Encoding.UTF8, leaveOpen: true))
        {
            bw.Write(doc.PageCount);
            for (int i = 0; i < doc.PageCount; i++)
            {
                var p = doc.Pages[i];
                bw.Write(Math.Round(p.Width.Point, 2));
                bw.Write(Math.Round(p.Height.Point, 2));
                bw.Write(p.Rotate);
                bw.Write(p.Contents.Elements.Count);
                for (int c = 0; c < p.Contents.Elements.Count; c++)
                {
                    var item = p.Contents.Elements.GetDictionary(c);
                    var raw = item?.Stream?.UnfilteredValue ?? item?.Stream?.Value;
                    if (raw is not null)
                    {
                        bw.Write(raw.Length);
                        bw.Write(raw);
                    }
                }
            }
        }
        ms.Position = 0;
        return sha.ComputeHash(ms);
    }
}
