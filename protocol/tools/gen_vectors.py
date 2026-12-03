#!/usr/bin/env python3
"""Generates protocol/testvectors/vectors.json: golden bytes for crossbeat.v1.

A minimal, independent proto3 encoder (no protoc needed). wear/ (Wire) and ios/
(hand-written codec) must encode these messages to exactly these bytes and decode
them back. Fields are written in field-number order, default values are omitted and
repeated scalars are packed, which is what proto3 encoders produce.

Usage: python3 -I protocol/tools/gen_vectors.py > protocol/testvectors/vectors.json
"""
import json
import struct


def varint(n):
    if n < 0:
        n += 1 << 64
    out = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def key(field, wire):
    return varint((field << 3) | wire)


def f_varint(field, n):
    return b"" if n == 0 else key(field, 0) + varint(n)


def f_bool(field, v):
    return b"" if not v else key(field, 0) + b"\x01"


def f_double(field, v):
    return b"" if v == 0.0 else key(field, 1) + struct.pack("<d", v)


def f_bytes(field, b):
    return b"" if len(b) == 0 else key(field, 2) + varint(len(b)) + b


def f_str(field, s):
    return f_bytes(field, s.encode("utf-8"))


def f_msg(field, b):
    # Sub-messages are written even when empty (presence matters for oneof).
    return key(field, 2) + varint(len(b)) + b


def f_packed(field, values):
    if not values:
        return b""
    body = b"".join(varint(v) for v in values)
    return key(field, 2) + varint(len(body)) + body


def envelope(field, body):
    return f_varint(1, 1) + f_msg(field, body)


def sample(sync_id, version, type_, start, end, value, unit, source):
    return (f_str(1, sync_id) + f_varint(2, version) + f_varint(3, type_) + f_varint(4, start)
            + f_varint(5, end) + f_double(6, value) + f_str(7, unit) + f_varint(8, source))


def workout(sync_id, version, type_, start, end, kcal, dist, source):
    return (f_str(1, sync_id) + f_varint(2, version) + f_varint(3, type_) + f_varint(4, start)
            + f_varint(5, end) + f_double(6, kcal) + f_double(7, dist) + f_varint(8, source))


def frames(payload, msg_id, att_mtu, flags=0, ver=1):
    chunk = att_mtu - 3 - 6
    parts = [payload[i:i + chunk] for i in range(0, len(payload), chunk)] or [b""]
    total = len(parts)
    return [bytes([ver, flags]) + struct.pack("<H", msg_id) + bytes([i, total]) + p
            for i, p in enumerate(parts)]


vectors = []


def add(name, description, value, data):
    vectors.append({"name": name, "description": description, "value": value, "hex": data.hex()})


hello = envelope(10, f_str(1, "1.0.0") + f_packed(2, [1]) + f_packed(3, [1, 2, 4, 5]) + f_str(4, "Galaxy Watch8"))
add("hello", "Envelope v1 with Hello", {
    "protocol_version": 1,
    "hello": {"app_version": "1.0.0", "supported_versions": [1],
              "capabilities": ["CAPABILITY_HEALTH", "CAPABILITY_FIND_DEVICE", "CAPABILITY_CONTACTS",
                               "CAPABILITY_NOTIFICATION_FILTER"],
              "device_name": "Galaxy Watch8"}}, hello)

add("device_status", "DeviceStatus 87% charging", {
    "protocol_version": 1, "device_status": {"battery_percent": 87, "charging": True}},
    envelope(11, f_varint(1, 87) + f_bool(2, True)))

batch = (f_msg(1, sample("hs:1:1764230400000:1764230460000", 1, 1, 1764230400000, 1764230460000, 72.0,
                         "count/min", 1))
         + f_msg(1, sample("sh:6:1764201600000:1764203400000", 2, 6, 1764201600000, 1764203400000, 3.0, "", 2))
         + f_msg(2, workout("sh:w:1764150000000", 1, 2, 1764150000000, 1764151800000, 312.5, 5012.25, 2)))
add("health_batch", "HealthBatch with a heart rate sample, a deep-sleep sample and a running workout", {
    "protocol_version": 1,
    "health_batch": {
        "samples": [
            {"sync_id": "hs:1:1764230400000:1764230460000", "sync_version": 1, "type": "HEALTH_TYPE_HEART_RATE",
             "start_epoch_ms": 1764230400000, "end_epoch_ms": 1764230460000, "value": 72.0, "unit": "count/min",
             "source": "SOURCE_WATCH_HEALTH_SERVICES"},
            {"sync_id": "sh:6:1764201600000:1764203400000", "sync_version": 2, "type": "HEALTH_TYPE_SLEEP_STAGE",
             "start_epoch_ms": 1764201600000, "end_epoch_ms": 1764203400000, "value": 3.0, "unit": "",
             "source": "SOURCE_SAMSUNG_HEALTH"}],
        "workouts": [
            {"sync_id": "sh:w:1764150000000", "sync_version": 1, "type": "WORKOUT_TYPE_RUNNING",
             "start_epoch_ms": 1764150000000, "end_epoch_ms": 1764151800000, "active_calories_kcal": 312.5,
             "distance_m": 5012.25, "source": "SOURCE_SAMSUNG_HEALTH"}]}}, envelope(20, batch))

add("health_ack", "HealthAck for two ids", {
    "protocol_version": 1, "health_ack": {"sync_ids": ["hs:1:1764230400000:1764230460000", "sh:w:1764150000000"]}},
    envelope(21, f_str(1, "hs:1:1764230400000:1764230460000") + f_str(1, "sh:w:1764150000000")))

add("find_device_ring", "FindDevice ring=true", {"protocol_version": 1, "find_device": {"ring": True}},
    envelope(30, f_bool(1, True)))
add("find_device_stop", "FindDevice ring=false (empty sub-message)", {"protocol_version": 1, "find_device": {}},
    envelope(30, b""))

add("camera_command", "CameraCommand CAPTURE with 3 s timer", {
    "protocol_version": 1, "camera_command": {"action": "CAMERA_ACTION_CAPTURE", "timer_seconds": 3}},
    envelope(40, f_varint(1, 2) + f_varint(2, 3)))
add("camera_state", "CameraState ready, back camera, saved, 4-byte thumbnail", {
    "protocol_version": 1, "camera_state": {"ready": True, "last_result": "CAMERA_RESULT_SAVED",
                                            "thumbnail_jpeg_hex": "ffd8ffd9"}},
    envelope(41, f_bool(1, True) + f_varint(3, 1) + f_bytes(4, bytes.fromhex("ffd8ffd9"))))

add("camera_preview_on", "CameraCommand PREVIEW_ON", {
    "protocol_version": 1, "camera_command": {"action": "CAMERA_ACTION_PREVIEW_ON"}},
    envelope(40, f_varint(1, 5)))
add("camera_preview", "CameraPreview frame 7 with a 4-byte JPEG", {
    "protocol_version": 1, "camera_preview": {"jpeg_hex": "ffd8ffd9", "sequence": 7}},
    envelope(42, f_bytes(1, bytes.fromhex("ffd8ffd9")) + f_varint(2, 7)))

add("contacts_request", "Empty ContactsRequest", {"protocol_version": 1, "contacts_request": {}}, envelope(50, b""))
contact = f_str(1, "ABC-1") + f_str(2, "Mãe") + f_msg(3, f_str(1, "mobile") + f_str(2, "+55 11 91234-5678"))
add("contacts_list", "ContactsList with one contact (UTF-8 name), last page", {
    "protocol_version": 1, "contacts_list": {"contacts": [
        {"id": "ABC-1", "display_name": "Mãe", "phones": [{"label": "mobile", "number": "+55 11 91234-5678"}]}],
        "last": True}},
    envelope(51, f_msg(1, contact) + f_bool(2, True)))
add("call_contact", "CallContact", {
    "protocol_version": 1, "call_contact": {"contact_id": "ABC-1", "number": "+55 11 91234-5678"}},
    envelope(52, f_str(1, "ABC-1") + f_str(2, "+55 11 91234-5678")))

add("app_catalog", "AppCatalog with two apps, the second muted", {
    "protocol_version": 1, "app_catalog": {"apps": [
        {"app_id": "net.whatsapp.WhatsApp", "display_name": "WhatsApp"},
        {"app_id": "com.apple.MobileSMS", "display_name": "Mensagens", "muted": True}]}},
    envelope(60, f_msg(1, f_str(1, "net.whatsapp.WhatsApp") + f_str(2, "WhatsApp"))
             + f_msg(1, f_str(1, "com.apple.MobileSMS") + f_str(2, "Mensagens") + f_bool(3, True))))
add("notification_filter", "NotificationFilter muting one app", {
    "protocol_version": 1, "notification_filter": {"muted_app_ids": ["com.apple.MobileSMS"]}},
    envelope(61, f_str(1, "com.apple.MobileSMS")))

framing = [{
    "name": "hello_mtu23",
    "description": "The 'hello' vector split for ATT MTU 23 (14-byte chunks), msg_id 0x0102, flags 0",
    "att_mtu": 23, "msg_id": 258, "flags": 0, "payload_hex": hello.hex(),
    "frames_hex": [f.hex() for f in frames(hello, 0x0102, 23)],
}, {
    "name": "find_device_mtu185",
    "description": "Single-frame message at ATT MTU 185",
    "att_mtu": 185, "msg_id": 65535, "flags": 0, "payload_hex": envelope(30, f_bool(1, True)).hex(),
    "frames_hex": [f.hex() for f in frames(envelope(30, f_bool(1, True)), 0xFFFF, 185)],
}]

print(json.dumps({"protocol": "crossbeat.v1", "framing_version": 1, "messages": vectors, "framing": framing},
                 ensure_ascii=False, indent=2))
