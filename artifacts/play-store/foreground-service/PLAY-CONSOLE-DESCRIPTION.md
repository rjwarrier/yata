# YATA — foreground service special-use declaration

## Form selection

**Other: User-configured Tasker automation — Create Task.**

## Description to paste

YATA uses FOREGROUND_SERVICE_SPECIAL_USE for its optional Tasker “Create Task” integration. The user enables Tasker integration in YATA and configures a Tasker action or profile. When that action runs, the Tasker Plugin Library executes YATA's task-creation code, using a short-lived foreground service when required by Android's background-execution rules. This lets the requested task be saved while YATA's screen is closed. Execution must begin when the user runs the action or its configured event occurs; deferring it changes the automation's timing. Interrupting execution can leave the requested task unsaved and prevent subsequent Tasker actions from receiving a completion result. The service finishes after the action succeeds or fails; it does not run continuously. Users can disable the integration in YATA or remove the Tasker action/profile.

## Video

File: `yata-tasker-special-use.mp4` in this folder.

The recording demonstrates the installed YATA 0.96.2 (31) on the connected Pixel 9 Pro XL:

1. Enable Tasker integration in YATA → Navigation & Features.
2. Open the dedicated `YataPermissionDemo` Tasker task and its YATA Create Task action.
3. Show the configured title, “Review project plan”, and save the configuration.
4. Run the action in Tasker while YATA is not in the foreground.
5. Open the task that the action actually created in YATA.

This is a real screen recording. The opening idle period and excess ending hold were trimmed; no app UI was synthesized. The final clip is silent, approximately 52 seconds, H.264 MP4 at 1008 × 2244. The created task is opened using its YATA task link. It does not show a lasting service notification: this action finishes quickly, and the library supports both bound-service and foreground-service execution paths.

Upload the MP4 to a reviewer-accessible video host, then paste its viewing URL into the form's **Video link** field. A local Windows path is not a video URL. This recording has not been published or uploaded to a video host.

## Evidence and cleanup

The signed release bundle's merged manifest declares this permission through Tasker Plugin Library 0.4.10. Its `IntentServiceAction` is marked `specialUse`; the app's `CreateTaskRunner` validates the opt-in setting and saves the requested task. The library also merges a generic condition service, but YATA currently exposes only its Create Task action, so the description does not claim a condition feature.

The temporary Tasker task was removed after recording. The sample YATA task was moved to Trash. Demo mode and the original Tasker opt-in setting (off) were restored. All 530 original task records were verified unchanged. The original screen timeout, touch-indicator setting, Wi-Fi state and mobile-data state were preserved/restored. No app storage was cleared.

## References

- [Google Play: foreground service declarations and required video](https://support.google.com/googleplay/android-developer/answer/13392821?hl=en)
- [Android: foreground service types, including special use](https://developer.android.com/develop/background-work/services/fgs/service-types)

Google reviews whether a particular use qualifies. This text describes the current implementation; it is not an approval guarantee.
