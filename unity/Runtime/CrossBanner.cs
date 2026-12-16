using UnityEngine;

public class CrossBanner : MonoBehaviour
{
    [SerializeField] bool top = false;

    void OnEnable() { Call("show"); }
    void OnDisable() { Call("hide"); }

    void Call(string method)
    {
#if UNITY_ANDROID && !UNITY_EDITOR
        using (var player = new AndroidJavaClass("com.unity3d.player.UnityPlayer"))
        using (var activity = player.GetStatic<AndroidJavaObject>("currentActivity"))
        using (var bridge = new AndroidJavaClass("appbelix.cross.unity.CrossBannerBridge"))
        {
            if (method == "show") bridge.CallStatic(method, activity, top);
            else bridge.CallStatic(method, activity);
        }
#endif
    }
}
