using System;
using NAudio.CoreAudioApi;
using NAudio.CoreAudioApi.Interfaces;

namespace MicBridge.Audio;

/// <summary>
/// Raises <see cref="Changed"/> when an audio output appears, disappears or the default
/// speakers change. Called on a Windows audio thread: handlers must only post work elsewhere.
/// </summary>
public sealed class DeviceWatcher : IMMNotificationClient, IDisposable
{
    private readonly MMDeviceEnumerator _enumerator = new();

    public DeviceWatcher()
    {
        _enumerator.RegisterEndpointNotificationCallback(this);
    }

    public event Action? Changed;

    public void OnDeviceStateChanged(string deviceId, DeviceState newState) => Changed?.Invoke();

    public void OnDeviceAdded(string pwstrDeviceId) => Changed?.Invoke();

    public void OnDeviceRemoved(string deviceId) => Changed?.Invoke();

    public void OnDefaultDeviceChanged(DataFlow flow, Role role, string defaultDeviceId)
    {
        // Default speakers (for "hear yourself") or default microphone (the "default mic" button).
        if (role == Role.Multimedia || role == Role.Console) Changed?.Invoke();
    }

    public void OnPropertyValueChanged(string pwstrDeviceId, PropertyKey key)
    {
        // Volume, names and the like: nothing to do.
    }

    public void Dispose()
    {
        try { _enumerator.UnregisterEndpointNotificationCallback(this); }
        catch (Exception) { }
        _enumerator.Dispose();
    }
}
