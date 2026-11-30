#ifndef FAB_TELEMETRY_H
#define FAB_TELEMETRY_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define FAB_TELEMETRY_ROOM_KEY_MAX   96
#define FAB_TELEMETRY_ROOM_NAME_MAX  128
#define FAB_TELEMETRY_EXITS_MAX      256

#define FAB_CAP_ROOM_ID      (1u << 0)
#define FAB_CAP_ROOM_NAME    (1u << 1)
#define FAB_CAP_EXITS        (1u << 2)
#define FAB_CAP_EPOCH_COUNTS (1u << 3)

typedef struct FabMapperTelemetry {
    uint32_t struct_size;
    uint32_t capabilities;
    uint32_t restart_epoch;
    uint32_t restore_epoch;
    uint32_t undo_epoch;
    int32_t  room_id;
    char     room_key[FAB_TELEMETRY_ROOM_KEY_MAX];
    char     room_name[FAB_TELEMETRY_ROOM_NAME_MAX];
    char     exits_hint[FAB_TELEMETRY_EXITS_MAX];
} FabMapperTelemetry;

typedef int (*fab_read_mapper_state_fn)(FabMapperTelemetry *out);

#ifdef __cplusplus
}
#endif

#endif /* FAB_TELEMETRY_H */
