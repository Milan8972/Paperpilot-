using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using PdfSharpCore.Fonts;

namespace PaperPilot.Windows.Engines;

/// <summary>
/// Resolves standard Windows TrueType system font families (Segoe UI, Arial, Calibri, Times New Roman,
/// Georgia, Courier New, Consolas, Verdana, Tahoma, Segoe Script, Gabriola) for PdfSharpCore so
/// text editing, styled signatures, annotations, forms, and conversions match user font choices.
/// </summary>
public sealed class WindowsFontResolver : IFontResolver
{
    private static readonly object Sync = new();
    private static bool _registered;

    public static readonly IReadOnlyList<string> SupportedFamilies = new[]
    {
        "Segoe UI",
        "Arial",
        "Calibri",
        "Times New Roman",
        "Georgia",
        "Courier New",
        "Consolas",
        "Verdana",
        "Tahoma",
        "Segoe Script",
        "Gabriola"
    };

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
            EnsureImageSourceRegistered();
            _registered = true;
        }
    }

    private static void EnsureImageSourceRegistered()
    {
        try
        {
            const System.Reflection.BindingFlags staticPublic =
                System.Reflection.BindingFlags.Public | System.Reflection.BindingFlags.Static;

            var pdfSharpAsm = typeof(GlobalFontSettings).Assembly;
            Type? imageSourceType = pdfSharpAsm.GetType("MigraDocCore.DocumentObjectModel.MigraDoc.DocumentObjectModel.Shapes.ImageSource");
            if (imageSourceType is null)
            {
                foreach (var asm in AppDomain.CurrentDomain.GetAssemblies())
                {
                    imageSourceType = asm.GetType("MigraDocCore.DocumentObjectModel.MigraDoc.DocumentObjectModel.Shapes.ImageSource");
                    if (imageSourceType is not null) break;
                }
            }
            if (imageSourceType is null) return;

            var implProp = imageSourceType.GetProperty("ImageSourceImpl", staticPublic);
            var implField = implProp is null ? imageSourceType.GetField("ImageSourceImpl", staticPublic) : null;
            if (implProp is null && implField is null) return;

            object? currentImpl = implProp is not null ? implProp.GetValue(null) : implField!.GetValue(null);
            if (currentImpl is not null) return;

            object? instance = null;

            // 1. Try PdfSharpCore's generic ImageSharpImageSource<Rgba32>
            var genericImgSourceType = pdfSharpAsm.GetType("PdfSharpCore.Utils.ImageSharpImageSource`1");
            if (genericImgSourceType is not null)
            {
                var rgba32Type = Type.GetType("SixLabors.ImageSharp.PixelFormats.Rgba32, SixLabors.ImageSharp")
                    ?? AppDomain.CurrentDomain.GetAssemblies()
                        .Select(a => a.GetType("SixLabors.ImageSharp.PixelFormats.Rgba32"))
                        .FirstOrDefault(t => t is not null);
                if (rgba32Type is not null)
                {
                    var closed = genericImgSourceType.MakeGenericType(rgba32Type);
                    instance = Activator.CreateInstance(closed);
                }
            }

            // 2. Fallback to non-generic PdfSharpCore.Utils.ImageSharpImageSource if present
            if (instance is null)
            {
                var nonGenericImgSourceType = pdfSharpAsm.GetType("PdfSharpCore.Utils.ImageSharpImageSource");
                if (nonGenericImgSourceType is not null)
                {
                    instance = Activator.CreateInstance(nonGenericImgSourceType);
                }
            }

            if (instance is not null)
            {
                if (implProp is not null && implProp.CanWrite)
                    implProp.SetValue(null, instance);
                else if (implField is not null)
                    implField.SetValue(null, instance);
            }
        }
        catch
        {
            // Fall back to PdfSharpCore's built-in image source registration if available.
        }
    }

    public byte[] GetFont(string faceName)
    {
        var fontsDir = Environment.GetFolderPath(Environment.SpecialFolder.Fonts);
        var candidates = GetCandidateFiles(faceName);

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
        }

        // Fallback to any available system TrueType font
        foreach (var root in searchRoots)
        {
            if (!Directory.Exists(root)) continue;
            foreach (var anyTtf in Directory.EnumerateFiles(root, "*.ttf", SearchOption.AllDirectories))
            {
                return File.ReadAllBytes(anyTtf);
            }
        }

        throw new FileNotFoundException($"Could not locate a system TrueType font for '{faceName}'.");
    }

    public FontResolverInfo ResolveTypeface(string familyName, bool isBold, bool isItalic)
    {
        string normalized = NormalizeFamily(familyName);
        string suffix = (isBold, isItalic) switch
        {
            (true, true) => "BoldItalic",
            (true, false) => "Bold",
            (false, true) => "Italic",
            _ => "Regular"
        };
        return new FontResolverInfo($"{normalized}-{suffix}");
    }

    private static string NormalizeFamily(string? familyName)
    {
        var f = (familyName ?? string.Empty).Trim().ToLowerInvariant();
        if (f.Contains("arial") || f.Contains("helvetica")) return "Arial";
        if (f.Contains("calibri")) return "Calibri";
        if (f.Contains("times") || f.Contains("serif")) return "Times";
        if (f.Contains("georgia")) return "Georgia";
        if (f.Contains("courier") || f.Contains("mono")) return "Courier";
        if (f.Contains("consolas")) return "Consolas";
        if (f.Contains("verdana")) return "Verdana";
        if (f.Contains("tahoma")) return "Tahoma";
        if (f.Contains("script") || f.Contains("cursive") || f.Contains("brush")) return "SegoeScript";
        if (f.Contains("gabriola")) return "Gabriola";
        return "SegoeUI";
    }

    private static string[] GetCandidateFiles(string faceName) => faceName switch
    {
        "Arial-Bold" => new[] { "arialbd.ttf", "segoeuib.ttf", "LiberationSans-Bold.ttf", "DejaVuSans-Bold.ttf" },
        "Arial-Italic" => new[] { "ariali.ttf", "segoeuii.ttf", "LiberationSans-Italic.ttf", "DejaVuSans-Oblique.ttf" },
        "Arial-BoldItalic" => new[] { "arialbi.ttf", "segoeuiz.ttf", "LiberationSans-BoldItalic.ttf", "DejaVuSans-BoldOblique.ttf" },
        "Arial-Regular" => new[] { "arial.ttf", "segoeui.ttf", "LiberationSans-Regular.ttf", "DejaVuSans.ttf" },

        "Calibri-Bold" => new[] { "calibrib.ttf", "segoeuib.ttf", "arialbd.ttf", "DejaVuSans-Bold.ttf" },
        "Calibri-Italic" => new[] { "calibrii.ttf", "segoeuii.ttf", "ariali.ttf", "DejaVuSans-Oblique.ttf" },
        "Calibri-BoldItalic" => new[] { "calibriz.ttf", "segoeuiz.ttf", "arialbi.ttf", "DejaVuSans-BoldOblique.ttf" },
        "Calibri-Regular" => new[] { "calibri.ttf", "segoeui.ttf", "arial.ttf", "DejaVuSans.ttf" },

        "Times-Bold" => new[] { "timesbd.ttf", "georgiab.ttf", "LiberationSerif-Bold.ttf", "DejaVuSerif-Bold.ttf" },
        "Times-Italic" => new[] { "timesi.ttf", "georgiai.ttf", "LiberationSerif-Italic.ttf", "DejaVuSerif-Italic.ttf" },
        "Times-BoldItalic" => new[] { "timesbi.ttf", "georgiaz.ttf", "LiberationSerif-BoldItalic.ttf", "DejaVuSerif-BoldItalic.ttf" },
        "Times-Regular" => new[] { "times.ttf", "georgia.ttf", "LiberationSerif-Regular.ttf", "DejaVuSerif.ttf" },

        "Georgia-Bold" => new[] { "georgiab.ttf", "timesbd.ttf", "DejaVuSerif-Bold.ttf" },
        "Georgia-Italic" => new[] { "georgiai.ttf", "timesi.ttf", "DejaVuSerif-Italic.ttf" },
        "Georgia-BoldItalic" => new[] { "georgiaz.ttf", "timesbi.ttf", "DejaVuSerif-BoldItalic.ttf" },
        "Georgia-Regular" => new[] { "georgia.ttf", "times.ttf", "DejaVuSerif.ttf" },

        "Courier-Bold" => new[] { "courbd.ttf", "consolab.ttf", "LiberationMono-Bold.ttf", "DejaVuSansMono-Bold.ttf" },
        "Courier-Italic" => new[] { "couri.ttf", "consolai.ttf", "LiberationMono-Italic.ttf", "DejaVuSansMono-Oblique.ttf" },
        "Courier-BoldItalic" => new[] { "courbi.ttf", "consolaz.ttf", "LiberationMono-BoldItalic.ttf", "DejaVuSansMono-BoldOblique.ttf" },
        "Courier-Regular" => new[] { "cour.ttf", "consola.ttf", "LiberationMono-Regular.ttf", "DejaVuSansMono.ttf" },

        "Consolas-Bold" => new[] { "consolab.ttf", "courbd.ttf", "DejaVuSansMono-Bold.ttf" },
        "Consolas-Italic" => new[] { "consolai.ttf", "couri.ttf", "DejaVuSansMono-Oblique.ttf" },
        "Consolas-BoldItalic" => new[] { "consolaz.ttf", "courbi.ttf", "DejaVuSansMono-BoldOblique.ttf" },
        "Consolas-Regular" => new[] { "consola.ttf", "cour.ttf", "DejaVuSansMono.ttf" },

        "Verdana-Bold" => new[] { "verdanab.ttf", "segoeuib.ttf", "arialbd.ttf" },
        "Verdana-Italic" => new[] { "verdanai.ttf", "segoeuii.ttf", "ariali.ttf" },
        "Verdana-BoldItalic" => new[] { "verdanaz.ttf", "segoeuiz.ttf", "arialbi.ttf" },
        "Verdana-Regular" => new[] { "verdana.ttf", "segoeui.ttf", "arial.ttf" },

        "Tahoma-Bold" => new[] { "tahomabd.ttf", "segoeuib.ttf", "arialbd.ttf" },
        "Tahoma-Italic" => new[] { "segoeuii.ttf", "ariali.ttf" },
        "Tahoma-BoldItalic" => new[] { "segoeuiz.ttf", "arialbi.ttf" },
        "Tahoma-Regular" => new[] { "tahoma.ttf", "segoeui.ttf", "arial.ttf" },

        "SegoeScript-Bold" or "SegoeScript-BoldItalic" => new[] { "segoescb.ttf", "segoesc.ttf", "gabriola.ttf", "segoeuii.ttf", "DejaVuSerif-Italic.ttf" },
        "SegoeScript-Regular" or "SegoeScript-Italic" => new[] { "segoesc.ttf", "gabriola.ttf", "segoeuii.ttf", "DejaVuSerif-Italic.ttf" },

        "Gabriola-Regular" or "Gabriola-Bold" or "Gabriola-Italic" or "Gabriola-BoldItalic" => new[] { "gabriola.ttf", "segoesc.ttf", "georgiai.ttf", "DejaVuSerif-Italic.ttf" },

        "SegoeUI-Bold" => new[] { "segoeuib.ttf", "arialbd.ttf", "calibrib.ttf", "DejaVuSans-Bold.ttf" },
        "SegoeUI-Italic" => new[] { "segoeuii.ttf", "ariali.ttf", "calibrii.ttf", "DejaVuSans-Oblique.ttf" },
        "SegoeUI-BoldItalic" => new[] { "segoeuiz.ttf", "arialbi.ttf", "calibriz.ttf", "DejaVuSans-BoldOblique.ttf" },
        _ => new[] { "segoeui.ttf", "arial.ttf", "calibri.ttf", "DejaVuSans.ttf" }
    };
}
