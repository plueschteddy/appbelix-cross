// Assets/Appbelix/CrossIcon.cs – Icon-Karte (SDK ab 1.0.7): an ein GameObject hängen. Wirkt nur im Android-Build, nicht im Editor.
// Das Symbol "Empfehlung" liegt nativ über dem Spiel; die Karte "Anzeige" öffnet erst nach dem Antippen.
// Nur auf Menü-, Einstellungs- oder Ruhebildschirmen aktivieren (GameObject aktiv schalten), nicht während einer laufenden Spielrunde.
using UnityEngine;

public class CrossIcon : MonoBehaviour
{
    public enum Corner { TopStart = 0, TopEnd = 1, BottomStart = 2, BottomEnd = 3 }

    [SerializeField] string slot = "menu";
    [SerializeField] Corner corner = Corner.TopEnd;
    [SerializeField] int marginDp = 16; // Abstand zum Rand in dp (nicht in Pixeln)
    [SerializeField] int sizeDp = 48;   // mindestens 40 dp, sonst zählt die Einblendung nicht

    void OnEnable() { Call("show"); }
    void OnDisable() { Call("hide"); }

    void Call(string method)
    {
#if UNITY_ANDROID && !UNITY_EDITOR
        using (var player = new AndroidJavaClass("com.unity3d.player.UnityPlayer"))
        using (var activity = player.GetStatic<AndroidJavaObject>("currentActivity"))
        using (var bridge = new AndroidJavaClass("appbelix.cross.unity.CrossIconBridge"))
        {
            if (method == "show") bridge.CallStatic(method, activity, slot, (int)corner, marginDp, sizeDp);
            else bridge.CallStatic(method, activity, slot);
        }
#endif
    }
}
