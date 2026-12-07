// Records what native code receives from the window's input queue, as a native game would read it.

#include <android/input.h>
#include <android/looper.h>
#include <android/native_activity.h>
#include <android/native_window.h>
#include <stdio.h>
#include <string.h>

static FILE *out;

static const char *action_name(int32_t action) {
    switch (action & AMOTION_EVENT_ACTION_MASK) {
        case AMOTION_EVENT_ACTION_DOWN:
        case AMOTION_EVENT_ACTION_POINTER_DOWN:
            return "DOWN";
        case AMOTION_EVENT_ACTION_UP:
        case AMOTION_EVENT_ACTION_POINTER_UP:
            return "UP";
        case AMOTION_EVENT_ACTION_MOVE:
            return "MOVE";
        case AMOTION_EVENT_ACTION_CANCEL:
            return "CANCEL";
        default:
            return "OTHER";
    }
}

static void record(const AInputEvent *event) {
    int32_t action = AMotionEvent_getAction(event);
    size_t index = (action & AMOTION_EVENT_ACTION_POINTER_INDEX_MASK) >> AMOTION_EVENT_ACTION_POINTER_INDEX_SHIFT;
    if (out == NULL) return;
    fprintf(out, "native,%s,%d,%d,0x%x,%.1f,%.1f,%lld\n", action_name(action),
            AMotionEvent_getToolType(event, index), AInputEvent_getDeviceId(event),
            AMotionEvent_getFlags(event), AMotionEvent_getX(event, index), AMotionEvent_getY(event, index),
            (long long) AMotionEvent_getEventTime(event));
    fflush(out);
}

static int drain(int fd, int events, void *data) {
    AInputQueue *queue = data;
    AInputEvent *event = NULL;
    while (AInputQueue_getEvent(queue, &event) >= 0) {
        if (AInputQueue_preDispatchEvent(queue, event)) continue;
        int handled = 0;
        if (AInputEvent_getType(event) == AINPUT_EVENT_TYPE_MOTION) {
            record(event);
            handled = 1;
        }
        AInputQueue_finishEvent(queue, event, handled);
    }
    return 1;
}

static void queue_created(ANativeActivity *activity, AInputQueue *queue) {
    AInputQueue_attachLooper(queue, ALooper_forThread(), 1, drain, queue);
}

static void queue_destroyed(ANativeActivity *activity, AInputQueue *queue) {
    AInputQueue_detachLooper(queue);
}

// A window that never draws is not shown, and so would receive no touches.
static void draw(ANativeActivity *activity, ANativeWindow *window) {
    ANativeWindow_Buffer buffer;
    ANativeWindow_setBuffersGeometry(window, 0, 0, WINDOW_FORMAT_RGBA_8888);
    if (ANativeWindow_lock(window, &buffer, NULL) != 0) return;
    memset(buffer.bits, 0x40, (size_t) buffer.stride * buffer.height * 4);
    ANativeWindow_unlockAndPost(window);
}

static void destroyed(ANativeActivity *activity) {
    if (out != NULL) fclose(out);
    out = NULL;
}

JNIEXPORT void ANativeActivity_onCreate(ANativeActivity *activity, void *saved, size_t saved_size) {
    char path[512];
    snprintf(path, sizeof(path), "%s/native.csv", activity->internalDataPath);
    out = fopen(path, "w");
    if (out != NULL) {
        fprintf(out, "consumer,action,toolType,deviceId,flags,x,y,eventNs\n");
        fflush(out);
    }
    activity->callbacks->onInputQueueCreated = queue_created;
    activity->callbacks->onInputQueueDestroyed = queue_destroyed;
    activity->callbacks->onNativeWindowCreated = draw;
    activity->callbacks->onNativeWindowRedrawNeeded = draw;
    activity->callbacks->onDestroy = destroyed;
}
