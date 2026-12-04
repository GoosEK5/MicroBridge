using System.Windows.Media;
using System.Windows.Media.Imaging;
using QRCoder;

namespace MicBridge.Services;

/// <summary>Turns the pairing link into a crisp black-on-white QR image (one pixel per module).</summary>
public static class QrRenderer
{
    public static ImageSource Render(string text)
    {
        using var generator = new QRCodeGenerator();
        using QRCodeData data = generator.CreateQrCode(text, QRCodeGenerator.ECCLevel.M);
        var matrix = data.ModuleMatrix;
        int n = matrix.Count;
        var pixels = new byte[n * n * 4];
        for (int y = 0; y < n; y++)
        {
            for (int x = 0; x < n; x++)
            {
                byte v = matrix[y][x] ? (byte)0x10 : (byte)0xFF;
                int i = (y * n + x) * 4;
                pixels[i] = v;
                pixels[i + 1] = v;
                pixels[i + 2] = v;
                pixels[i + 3] = 255;
            }
        }
        BitmapSource bitmap = BitmapSource.Create(n, n, 96, 96, PixelFormats.Bgra32, null, pixels, n * 4);
        bitmap.Freeze();
        return bitmap;
    }
}
