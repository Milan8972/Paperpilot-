using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using PaperPilot.Windows.Engines;
using PaperPilot.Windows.Models;

namespace PaperPilot.Windows.Services;

/// <summary>
/// Dedicated multi-file Batch Processing Coordinator supporting:
/// - Queue management (add/remove/clear files)
/// - Real operations (compress presets, merge, rotate, watermark, scrub metadata, Bates, convert DOCX/XLSX/PPTX/TXT/RTF/HTML, protect)
/// - Start, Pause/Resume, Cancel, and Retry Failed Items
/// - Per-file & overall progress reporting
/// - Strict guarantee that original input files are NEVER overwritten
/// </summary>
public sealed class BatchProcessingCoordinator
{
    private readonly IPdfEngineService _engine;
    private readonly ManualResetEventSlim _pauseGate = new(initialState: true);
    private CancellationTokenSource? _cts;

    public bool IsRunning { get; private set; }
    public bool IsPaused => !_pauseGate.IsSet;

    public BatchProcessingCoordinator(IPdfEngineService engine)
    {
        _engine = engine;
    }

    public void Pause() => _pauseGate.Reset();
    public void Resume() => _pauseGate.Set();

    public void Cancel()
    {
        _pauseGate.Set();
        try { _cts?.Cancel(); } catch { }
    }

    public async Task<IReadOnlyList<BatchJobItem>> ExecuteAsync(
        IReadOnlyList<BatchJobItem> items,
        BatchOperationKind operation,
        string outputDirectory,
        string? parameter,
        bool onlyRetryFailed,
        Action<BatchJobItem, int, int>? onProgress = null,
        CancellationToken externalCt = default)
    {
        if (items.Count == 0) return Array.Empty<BatchJobItem>();

        Directory.CreateDirectory(outputDirectory);
        _pauseGate.Set();
        _cts?.Dispose();
        _cts = CancellationTokenSource.CreateLinkedTokenSource(externalCt);
        var ct = _cts.Token;
        IsRunning = true;

        var working = items.ToList();
        var targets = onlyRetryFailed
            ? working.Select((item, idx) => (item, idx)).Where(x => x.item.Status == BatchJobStatus.Failed || x.item.Status == BatchJobStatus.Canceled).ToList()
            : working.Select((item, idx) => (item, idx)).ToList();

        try
        {
            if (operation == BatchOperationKind.Merge)
            {
                var validSources = targets.Select(t => t.item.SourcePath).Where(File.Exists).ToList();
                string mergedOut = BuildSafeNonOverwritingPath(outputDirectory, $"PaperPilot_Batch_Merged_{DateTime.Now:yyyyMMdd_HHmmss}", ".pdf", validSources);
                var res = await _engine.MergeAsync(validSources, mergedOut, ct);
                for (int k = 0; k < targets.Count; k++)
                {
                    var (item, idx) = targets[k];
                    working[idx] = item with
                    {
                        Status = res.Success ? BatchJobStatus.Succeeded : BatchJobStatus.Failed,
                        Message = res.Message,
                        OutputPath = res.OutputPath
                    };
                    onProgress?.Invoke(working[idx], k + 1, targets.Count);
                }
                return working;
            }

            int completed = 0;
            foreach (var (item, idx) in targets)
            {
                // Respect pause cleanly without spinning CPU
                await WaitWhilePausedAsync(ct);

                if (ct.IsCancellationRequested)
                {
                    working[idx] = item with { Status = BatchJobStatus.Canceled, Message = "Canceled by user." };
                    onProgress?.Invoke(working[idx], completed, targets.Count);
                    continue;
                }

                working[idx] = item with { Status = BatchJobStatus.Running, Message = $"Running {operation}..." };
                onProgress?.Invoke(working[idx], completed, targets.Count);

                try
                {
                    if (!File.Exists(item.SourcePath))
                    {
                        working[idx] = item with { Status = BatchJobStatus.Failed, Message = "Source file no longer exists on disk." };
                    }
                    else
                    {
                        var res = await RunSingleOperationAsync(item.SourcePath, operation, outputDirectory, parameter, ct);
                        working[idx] = item with
                        {
                            Status = res.Success ? BatchJobStatus.Succeeded : BatchJobStatus.Failed,
                            Message = res.Message,
                            OutputPath = res.OutputPath
                        };
                    }
                }
                catch (OperationCanceledException)
                {
                    working[idx] = item with { Status = BatchJobStatus.Canceled, Message = "Canceled by user." };
                }
                catch (Exception ex)
                {
                    working[idx] = item with { Status = BatchJobStatus.Failed, Message = ex.Message };
                }

                completed++;
                onProgress?.Invoke(working[idx], completed, targets.Count);
            }
        }
        finally
        {
            IsRunning = false;
            _pauseGate.Set();
        }

        return working;
    }

    private Task<PdfOperationResult> RunSingleOperationAsync(
        string sourcePath,
        BatchOperationKind operation,
        string outputDirectory,
        string? parameter,
        CancellationToken ct)
    {
        string baseName = Path.GetFileNameWithoutExtension(sourcePath);
        string[] guard = { sourcePath };

        return operation switch
        {
            BatchOperationKind.CompressLow => _engine.CompressWithPresetAsync(sourcePath, PdfCompressionPreset.Low, BuildSafeNonOverwritingPath(outputDirectory, $"{baseName}_compressed_low", ".pdf", guard), ct),
            BatchOperationKind.CompressMedium => _engine.CompressWithPresetAsync(sourcePath, PdfCompressionPreset.Medium, BuildSafeNonOverwritingPath(outputDirectory, $"{baseName}_compressed", ".pdf", guard), ct),
            BatchOperationKind.CompressHigh => _engine.CompressWithPresetAsync(sourcePath, PdfCompressionPreset.High, BuildSafeNonOverwritingPath(outputDirectory, $"{baseName}_compressed_high", ".pdf", guard), ct),
            BatchOperationKind.Rotate90 => _engine.RotatePageAsync(sourcePath, 0, 90, BuildSafeNonOverwritingPath(outputDirectory, $"{baseName}_rotated", ".pdf", guard), ct),
            BatchOperationKind.Watermark => _engine.AddWatermarkAndPageNumbersAsync(sourcePath, string.IsNullOrWhiteSpace(parameter) ? "CONFIDENTIAL" : parameter.Trim(), true, BuildSafeNonOverwritingPath(outputDirectory, $"{baseName}_watermarked", ".pdf", guard), ct),
            BatchOperationKind.ScrubMetadata => _engine.ScrubMetadataAsync(sourcePath, BuildSafeNonOverwritingPath(outputDirectory, $"{baseName}_clean", ".pdf", guard), ct),
            BatchOperationKind.BatesNumbering => _engine.AddHeaderFooterBatesBackgroundAsync(
                sourcePath,
                new HeaderFooterBatesRequest(AddBatesNumbering: true, BatesPrefix: string.IsNullOrWhiteSpace(parameter) ? "DOC-" : parameter.Trim()),
                BuildSafeNonOverwritingPath(outputDirectory, $"{baseName}_bates", ".pdf", guard),
                ct),
            BatchOperationKind.ConvertToDocx => _engine.ConvertPdfToDocxAsync(sourcePath, BuildSafeNonOverwritingPath(outputDirectory, baseName, ".docx", guard), ct),
            BatchOperationKind.ConvertToXlsx => _engine.ConvertPdfToXlsxAsync(sourcePath, BuildSafeNonOverwritingPath(outputDirectory, baseName, ".xlsx", guard), ct),
            BatchOperationKind.ConvertToPptx => _engine.ConvertPdfToPptxAsync(sourcePath, BuildSafeNonOverwritingPath(outputDirectory, baseName, ".pptx", guard), ct),
            BatchOperationKind.ConvertToTxt => _engine.ConvertPdfToTextAsync(sourcePath, BuildSafeNonOverwritingPath(outputDirectory, baseName, ".txt", guard), ct),
            BatchOperationKind.ConvertToRtf => _engine.ConvertPdfToRtfAsync(sourcePath, BuildSafeNonOverwritingPath(outputDirectory, baseName, ".rtf", guard), ct),
            BatchOperationKind.ConvertToHtml => _engine.ConvertPdfToHtmlAsync(sourcePath, BuildSafeNonOverwritingPath(outputDirectory, baseName, ".html", guard), ct),
            BatchOperationKind.ProtectWithPassword => string.IsNullOrWhiteSpace(parameter)
                ? Task.FromResult(new PdfOperationResult(false, "Batch Protect", "Enter a password in the Parameter box before running Batch Protect."))
                : _engine.ProtectPdfAsync(sourcePath, parameter, parameter, true, false, false, BuildSafeNonOverwritingPath(outputDirectory, $"{baseName}_protected", ".pdf", guard), ct),
            _ => Task.FromResult(new PdfOperationResult(false, "Batch", $"Unsupported operation {operation}."))
        };
    }

    /// <summary>
    /// Ensures batch output files never overwrite any original source file (or existing output collision).
    /// </summary>
    public static string BuildSafeNonOverwritingPath(string outputDirectory, string baseName, string ext, IReadOnlyList<string> protectedSourcePaths)
    {
        var protectedFull = new HashSet<string>(
            protectedSourcePaths.Where(p => !string.IsNullOrWhiteSpace(p)).Select(Path.GetFullPath),
            StringComparer.OrdinalIgnoreCase);

        string candidate = Path.GetFullPath(Path.Combine(outputDirectory, $"{baseName}{ext}"));
        int suffix = 1;
        while (protectedFull.Contains(candidate) || File.Exists(candidate))
        {
            candidate = Path.GetFullPath(Path.Combine(outputDirectory, $"{baseName}_{suffix++}{ext}"));
        }
        return candidate;
    }

    private async Task WaitWhilePausedAsync(CancellationToken ct)
    {
        while (!_pauseGate.IsSet)
        {
            ct.ThrowIfCancellationRequested();
            await Task.Delay(80, ct);
        }
    }
}
