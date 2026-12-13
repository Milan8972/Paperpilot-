using System;
using System.Globalization;
using PdfSharpCore.Drawing;

namespace PaperPilot.Windows.Engines;

internal static class PdfColorHelpers
{
    public static XColor ParseHexColor(string? hex, double opacity = 1.0, XColor? fallback = null)
    {
        var def = fallback ?? XColors.Black;
        byte alpha = (byte)Math.Clamp((int)Math.Round(opacity * 255.0), 0, 255);
        if (string.IsNullOrWhiteSpace(hex))
            return XColor.FromArgb(alpha, def.R, def.G, def.B);

        string clean = hex.Trim().TrimStart('#');
        try
        {
            if (clean.Length == 6)
            {
                byte r = byte.Parse(clean.Substring(0, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                byte g = byte.Parse(clean.Substring(2, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                byte b = byte.Parse(clean.Substring(4, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                return XColor.FromArgb(alpha, r, g, b);
            }
            if (clean.Length == 8)
            {
                byte parsedA = byte.Parse(clean.Substring(0, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                byte r = byte.Parse(clean.Substring(2, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                byte g = byte.Parse(clean.Substring(4, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                byte b = byte.Parse(clean.Substring(6, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                byte effectiveA = (byte)Math.Clamp((int)Math.Round(parsedA * Math.Clamp(opacity, 0.0, 1.0)), 0, 255);
                return XColor.FromArgb(effectiveA, r, g, b);
            }
        }
        catch
        {
            // Fall through to default color.
        }
        return XColor.FromArgb(alpha, def.R, def.G, def.B);
    }

    public static XFontStyle BuildFontStyle(bool isBold, bool isItalic, bool isUnderline, bool isStrikethrough)
    {
        XFontStyle style = XFontStyle.Regular;
        if (isBold && isItalic) style = XFontStyle.BoldItalic;
        else if (isBold) style = XFontStyle.Bold;
        else if (isItalic) style = XFontStyle.Italic;

        if (isUnderline) style |= XFontStyle.Underline;
        if (isStrikethrough) style |= XFontStyle.Strikeout;
        return style;
    }
}
