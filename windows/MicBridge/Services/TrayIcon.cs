using System;
using System.Drawing;
using System.IO;
using System.Windows.Forms;

namespace MicBridge.Services;

/// <summary>Icon next to the clock: left click opens the window, right click shows the menu.</summary>
public sealed class TrayIcon : IDisposable
{
    private readonly NotifyIcon _icon;
    private readonly ToolStripMenuItem _muteItem;

    public event Action? ShowRequested;
    public event Action? ToggleMuteRequested;
    public event Action? ExitRequested;

    public TrayIcon()
    {
        var menu = new ContextMenuStrip();
        menu.Items.Add("Відкрити MicBridge", null, (_, _) => ShowRequested?.Invoke());
        _muteItem = new ToolStripMenuItem("Вимкнути мікрофон", null, (_, _) => ToggleMuteRequested?.Invoke());
        menu.Items.Add(_muteItem);
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Вийти", null, (_, _) => ExitRequested?.Invoke());

        _icon = new NotifyIcon
        {
            Text = "MicBridge",
            Icon = LoadIcon(),
            ContextMenuStrip = menu,
            Visible = true,
        };
        _icon.MouseClick += (_, e) =>
        {
            if (e.Button == MouseButtons.Left) ShowRequested?.Invoke();
        };
    }

    public void Update(string tooltip, bool muted)
    {
        _icon.Text = tooltip.Length > 63 ? tooltip.Substring(0, 63) : tooltip;
        _muteItem.Text = muted ? "Увімкнути мікрофон" : "Вимкнути мікрофон";
    }

    public void ShowHint(string title, string text)
    {
        _icon.ShowBalloonTip(4000, title, text, ToolTipIcon.Info);
    }

    private static Icon LoadIcon()
    {
        try
        {
            Stream? s = System.Windows.Application.GetResourceStream(new Uri("pack://application:,,,/Assets/app.ico"))?.Stream;
            if (s != null) return new Icon(s, SystemInformation.SmallIconSize);
        }
        catch (Exception) { }
        return SystemIcons.Application;
    }

    public void Dispose()
    {
        _icon.Visible = false;
        _icon.Dispose();
    }
}
