using System;
using Microsoft.UI.Xaml.Data;
using Microsoft.UI.Xaml.Media;
using Windows.UI;

namespace PaperPilot.Windows.Converters;

/// <summary>
/// Maps ActivityLogEntry.AccentKind ("Red", "Amber", "Blue", "Cyan", "Green")
/// to vivid color-coded icon foreground brushes matching the PaperPilot reference UI.
/// </summary>
public sealed class AccentKindToBrushConverter : IValueConverter
{
    public object Convert(object value, Type targetType, object parameter, string language)
    {
        var kind = value as string ?? "Blue";
        bool isBackground = string.Equals(parameter as string, "Bg", StringComparison.OrdinalIgnoreCase);

        if (isBackground)
        {
            return kind switch
            {
                "Red" => new SolidColorBrush(Color.FromArgb(34, 229, 57, 53)),
                "Amber" => new SolidColorBrush(Color.FromArgb(38, 245, 158, 11)),
                "Cyan" => new SolidColorBrush(Color.FromArgb(34, 14, 165, 233)),
                "Green" => new SolidColorBrush(Color.FromArgb(34, 22, 163, 74)),
                _ => new SolidColorBrush(Color.FromArgb(34, 22, 119, 242))
            };
        }

        return kind switch
        {
            "Red" => new SolidColorBrush(Color.FromArgb(255, 229, 57, 53)),
            "Amber" => new SolidColorBrush(Color.FromArgb(255, 245, 158, 11)),
            "Cyan" => new SolidColorBrush(Color.FromArgb(255, 14, 165, 233)),
            "Green" => new SolidColorBrush(Color.FromArgb(255, 22, 163, 74)),
            _ => new SolidColorBrush(Color.FromArgb(255, 22, 119, 242))
        };
    }

    public object ConvertBack(object value, Type targetType, object parameter, string language) =>
        throw new NotSupportedException();
}
