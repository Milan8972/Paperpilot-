using System;
using System.Collections.Generic;
using System.IO;
using PdfSharpCore.Pdf;
using PdfSharpCore.Pdf.IO;

namespace PaperPilot.Windows.Engines;

/// <summary>
/// Atomic PDF persistence and validation helpers to prevent file corruption during saves or crashes.
/// </summary>
public static class PdfEngineIo
{
    public static void EnsureParentDirectory(string path)
    {
        var dir = Path.GetDirectoryName(path);
        if (!string.IsNullOrWhiteSpace(dir))
            Directory.CreateDirectory(dir);
    }

    /// <summary>
    /// Writes the PDF to a sibling temporary file, verifies its PDF header & readability,
    /// and atomically swaps it into place so partial/crash writes never corrupt the destination.
    /// </summary>
    public static void SaveDocumentAtomically(PdfDocument document, string outputPath)
    {
        EnsureParentDirectory(outputPath);
        string tempPath = $"{outputPath}.tmp.{Guid.NewGuid():N}";
        try
        {
            document.Save(tempPath);
            ValidatePdfFile(tempPath);
            File.Move(tempPath, outputPath, overwrite: true);
        }
        catch
        {
            TryDeleteQuietly(tempPath);
            throw;
        }
    }

    public static void WriteBytesAtomically(byte[] bytes, string outputPath)
    {
        EnsureParentDirectory(outputPath);
        string tempPath = $"{outputPath}.tmp.{Guid.NewGuid():N}";
        try
        {
            File.WriteAllBytes(tempPath, bytes);
            File.Move(tempPath, outputPath, overwrite: true);
        }
        catch
        {
            TryDeleteQuietly(tempPath);
            throw;
        }
    }

    public static void ValidatePdfFile(string pdfPath)
    {
        if (!File.Exists(pdfPath))
            throw new IOException($"PDF output was not created: {pdfPath}");

        var fi = new FileInfo(pdfPath);
        if (fi.Length < 64)
            throw new InvalidDataException($"PDF output is empty or truncated ({fi.Length} bytes).");

        using (var fs = File.OpenRead(pdfPath))
        {
            Span<byte> header = stackalloc byte[5];
            int read = fs.Read(header);
            if (read < 5 || header[0] != (byte)'%' || header[1] != (byte)'P' || header[2] != (byte)'D' || header[3] != (byte)'F' || header[4] != (byte)'-')
                throw new InvalidDataException("Output file does not start with a valid %PDF- header.");
        }

        // Verify the resulting PDF reopens cleanly (skip when encrypted without password).
        try
        {
            using var verify = PdfReader.Open(pdfPath, PdfDocumentOpenMode.InformationOnly);
            if (verify.PageCount < 1)
                throw new InvalidDataException("Output PDF contains 0 pages.");
        }
        catch (PdfReaderException ex) when (ex.Message.Contains("password", StringComparison.OrdinalIgnoreCase))
        {
            // Password-protected PDFs legitimately require a password to inspect.
        }
    }

    public static PdfDocument OpenForModification(string sourcePath, string? password = null)
    {
        if (string.IsNullOrWhiteSpace(sourcePath) || !File.Exists(sourcePath))
            throw new FileNotFoundException($"PDF file not found: {sourcePath}");

        // Read into memory first so the source file is never file-locked during save/overwrite.
        byte[] bytes = File.ReadAllBytes(sourcePath);
        var ms = new MemoryStream(bytes);
        return string.IsNullOrEmpty(password)
            ? PdfReader.Open(ms, PdfDocumentOpenMode.Modify)
            : PdfReader.Open(ms, password, PdfDocumentOpenMode.Modify);
    }

    public static PdfDocument OpenForImport(string sourcePath, string? password = null)
    {
        if (string.IsNullOrWhiteSpace(sourcePath) || !File.Exists(sourcePath))
            throw new FileNotFoundException($"PDF file not found: {sourcePath}");

        byte[] bytes = File.ReadAllBytes(sourcePath);
        var ms = new MemoryStream(bytes);
        return string.IsNullOrEmpty(password)
            ? PdfReader.Open(ms, PdfDocumentOpenMode.Import)
            : PdfReader.Open(ms, password, PdfDocumentOpenMode.Import);
    }

    public static void TryDeleteQuietly(string? path)
    {
        try
        {
            if (!string.IsNullOrWhiteSpace(path) && File.Exists(path))
                File.Delete(path);
        }
        catch { }
    }
}
