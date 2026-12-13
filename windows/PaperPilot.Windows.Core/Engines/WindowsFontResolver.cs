using System;
using System.Collections.Generic;
using System.IO;
using PdfSharpCore.Fonts;

namespace PaperPilot.Windows.Engines;

/// <summary>
/// Resolves standard Windows TrueType system fonts (Segoe UI / Arial / Calibri) for PdfSharpCore
/// so text drawing, annotations, watermarks, signatures, form fields, and templates never fail on Windows.
/// </summary>
public sealed class WindowsFontResolver : IFontResolver
{
    private static readonly object Sync = new();
    private static bool _registered;

    public string DefaultFontName => "Segoe UI";

    public static void EnsureRegistered()
    {
        if (_registered) return;
        lock (Sync)
        {
            if (_registered) return;
            if (GlobalFontSettings.FontResolver is null)
            {
                GlobalFontSettings.FontResolver = new WindowsFontResolver();
            }
            _registered = true;
        }
    }

    public byte[] GetFont(string faceName)
    {
        var fontsDir = Environment.GetFolderPath(Environment.SpecialFolder.Fonts);
        var candidates = faceName switch
        {
            "PaperPilot-Bold" => new[] { "segoeuib.ttf", "arialbd.ttf", "calibrib.ttf", "DejaVuSans-Bold.ttf" },
            "PaperPilot-Italic" => new[] { "segoeuii.ttf", "ariali.ttf", "calibrii.ttf", "DejaVuSans-Oblique.ttf" },
            "PaperPilot-BoldItalic" => new[] { "segoeuiz.ttf", "arialbi.ttf", "calibriz.ttf", "DejaVuSans-BoldOblique.ttf" },
            _ => new[] { "segoeui.ttf", "arial.ttf", "calibri.ttf", "DejaVuSans.ttf" }
        };

        var searchRoots = new List<string>();
        if (!string.IsNullOrWhiteSpace(fontsDir) && Directory.Exists(fontsDir))
            searchRoots.Add(fontsDir);
        searchRoots.Add("/usr/share/fonts/truetype/dejavu");
        searchRoots.Add("/usr/share/fonts/truetype/liberation");

        foreach (var root in searchRoots)
        {
            if (!Directory.Exists(root)) continue;
            foreach (var fileName in candidates)
            {
                var full = Path.Combine(root, fileName);
                if (File.Exists(full))
                    return File.ReadAllBytes(full);
            }
            foreach (var anyTtf in Directory.EnumerateFiles(root, "*.ttf", SearchOption.AllDirectories))
            {
                return File.ReadAllBytes(anyTtf);
            }
        }

        throw new FileNotFoundException($"Could not locate a system TrueType font for '{faceName}'.");
    }

    public FontResolverInfo ResolveTypeface(string familyName, bool isBold, bool isItalic)
    {
        if (isBold && isItalic) return new FontResolverInfo("PaperPilot-BoldItalic");
        if (isBold) return new FontResolverInfo("PaperPilot-Bold");
        if (isItalic) return new FontResolverInfo("PaperPilot-Italic");
        return new FontResolverInfo("PaperPilot-Regular");
    }
}
