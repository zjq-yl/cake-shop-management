"""Exercise real HTTP APIs against a disposable MySQL schema, never the business database.

Build backend first. Requires Python requests and PyMySQL; reads backend/.env locally.
"""
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta
from pathlib import Path
import json
import os
import re
import secrets
import socket
import subprocess
import time
import uuid
from urllib.parse import urlparse

import pymysql
import requests

ROOT = Path(__file__).resolve().parents[1]
config = {}
for line in (ROOT / "backend/.env").read_text(encoding="utf-8-sig").splitlines():
    if "=" in line and not line.lstrip().startswith("#"):
        key, value = line.split("=", 1)
        config[key.strip()] = value.strip()
url = urlparse(config.get("DB_URL", "jdbc:mysql://localhost:3306/meiduo_cake_shop").removeprefix("jdbc:"))
schema = "meiduo_verify_" + uuid.uuid4().hex[:12]
assert re.fullmatch(r"meiduo_verify_[a-f0-9]{12}", schema)
connection = pymysql.connect(host=url.hostname, port=url.port or 3306,
                             user=config.get("DB_USERNAME", "root"), password=config["DB_PASSWORD"], autocommit=True)
with connection.cursor() as cursor:
    cursor.execute(f"CREATE DATABASE `{schema}` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci")
with socket.socket() as sock:
    sock.bind(("127.0.0.1", 0))
    port = sock.getsockname()[1]
base = f"http://127.0.0.1:{port}/api"
password = secrets.token_urlsafe(18)
env = dict(os.environ, DB_URL=f"jdbc:mysql://{url.hostname}:{url.port or 3306}/{schema}?serverTimezone=Asia/Shanghai",
           DB_USERNAME=config.get("DB_USERNAME", "root"), DB_PASSWORD=config["DB_PASSWORD"],
           INITIAL_ADMIN_PHONE="13900000001", INITIAL_ADMIN_PASSWORD=password,
           PICKUP_CODE_KEY=config["PICKUP_CODE_KEY"], SERVER_PORT=str(port),
           UPLOAD_DIRECTORY=str(ROOT / "backend/target" / schema / "uploads"))
artifact = ROOT / "backend/target/cake-shop-backend-1.0.0-SNAPSHOT.jar"
log_path = ROOT / "backend/target/verification.log"
log = log_path.open("w", encoding="utf-8")
process = subprocess.Popen(["java", "-jar", str(artifact)], cwd=ROOT / "backend", env=env, stdout=log,
                           stderr=subprocess.STDOUT, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
checks = 0


def call(client, method, path, body=None, expected=200, **kwargs):
    global checks
    if method not in {"GET", "HEAD", "OPTIONS"}:
        csrf = client.get(base + "/csrf", timeout=10).json()["data"]
        client.headers[csrf["headerName"]] = csrf["token"]
    response = client.request(method, base + path, json=body, timeout=20, **kwargs)
    assert response.status_code == expected, f"{method} {path}: {response.status_code}, expected {expected}: {response.text[:500]}"
    checks += 1
    return response.json().get("data")


def sql(query, args=()):
    with connection.cursor() as cursor:
        cursor.execute(f"USE `{schema}`")
        cursor.execute(query, args)
        return cursor.fetchall()


def client(phone=None, create=False):
    session = requests.Session()
    if phone:
        call(session, "POST", "/auth/register" if create else "/auth/login",
             {"phone": phone, "password": password, "nickname": "Verification customer"})
    return session


try:
    for _ in range(90):
        try:
            if requests.get(base + "/health", timeout=1).status_code == 200:
                break
        except requests.RequestException:
            pass
        if process.poll() is not None:
            raise RuntimeError(f"Backend startup failed; inspect {log_path}")
        time.sleep(1)
    else:
        raise RuntimeError(f"Backend startup timeout; inspect {log_path}")
    guest = client()
    call(guest, "GET", "/orders", expected=401)
    admin = client("13900000001")
    customer = client("13900000002", True)
    outsider = client("13900000003", True)
    call(customer, "GET", "/admin/accounts", expected=403)
    call(admin, "GET", "/staff/orders", expected=403)
    staff_accounts = []
    for index in range(2):
        phone = f"1390000001{index}"
        created = call(admin, "POST", "/admin/accounts", {"phone": phone, "nickname": f"Baker {index}", "enabled": True})
        session = requests.Session()
        call(session, "POST", "/auth/login", {"phone": phone, "password": created["temporaryPassword"]})
        staff_accounts.append((session, created["account"]["id"]))
    staff, staff_id = staff_accounts[0]
    second_staff, second_id = staff_accounts[1]
    catalog = call(guest, "GET", "/cakes?size=100")
    assert len(catalog["items"]) == 18
    cake = catalog["items"][0]
    cake_id = cake["id"]
    size_id = cake["variants"][0]["id"]
    tomorrow = (date.today() + timedelta(days=1)).isoformat()
    slot = call(admin, "POST", "/admin/slots", {"date": tomorrow, "startTime": "14:00", "endTime": "15:00", "capacity": 20, "enabled": True})
    call(admin, "POST", "/admin/slots", {"date": tomorrow, "startTime": "14:30", "endTime": "15:30", "capacity": 20, "enabled": True}, expected=409)

    def draft(session=customer, slot_id=slot["id"]):
        quote = call(session, "POST", "/orders/quote", {"cakeId": cake_id, "sizeOptionId": size_id, "optionIds": []})
        return {"requestNo": str(uuid.uuid4()), "cakeId": cake_id, "sizeOptionId": size_id,
                "slotId": slot_id, "contact": "Test buyer", "phone": "13900000002", "greeting": "Happy birthday",
                "note": "Workflow verification", "optionIds": [], "quoteHash": quote["hash"]}

    body = draft()
    order = call(customer, "POST", "/orders", body)
    order_id = order["id"]
    assert order["status"] == "PENDING_PAY"
    assert call(customer, "POST", "/orders", body)["id"] == order_id
    call(customer, "POST", "/orders", dict(body, contact="Different"), expected=409)
    call(outsider, "GET", f"/orders/{order_id}", expected=404)
    call(outsider, "GET", f"/orders/{order_id}/timeline", expected=404)
    call(staff, "POST", f"/staff/orders/{order_id}/accept", expected=409)
    failed = call(customer, "POST", f"/orders/{order_id}/pay", {"requestNo": str(uuid.uuid4()), "success": False})
    assert failed["status"] == "PENDING_PAY"
    payment = {"requestNo": str(uuid.uuid4()), "success": True}
    assert call(customer, "POST", f"/orders/{order_id}/pay", payment)["status"] == "PENDING_ACCEPT"
    call(customer, "POST", f"/orders/{order_id}/pay", payment)
    assert sql("SELECT COUNT(*) FROM payment_record WHERE order_id=%s AND result='SUCCESS'", (order_id,))[0][0] == 1
    call(staff, "POST", f"/staff/orders/{order_id}/accept")
    call(customer, "POST", f"/orders/{order_id}/cancel", {"reason": "Too late"}, expected=409)
    call(second_staff, "POST", f"/staff/orders/{order_id}/ready", expected=403)
    call(admin, "PATCH", f"/admin/accounts/{staff_id}/status", {"enabled": False, "reason": "Active production"}, expected=409)
    call(staff, "POST", f"/staff/orders/{order_id}/transfer", {"staffId": second_id, "reason": "Shift change"})
    call(staff, "POST", f"/staff/orders/{order_id}/ready", expected=403)
    call(second_staff, "POST", f"/staff/orders/{order_id}/notes", {"reason": "Packaging confirmed"})
    ready = call(second_staff, "POST", f"/staff/orders/{order_id}/ready")
    assert ready["pickupCode"] is None
    customer_order = call(customer, "GET", f"/orders/{order_id}")
    pickup = {"orderNo": order["orderNo"], "code": customer_order["pickupCode"]}
    call(staff, "POST", "/staff/pickup/check", dict(pickup, code="999999" if pickup["code"] != "999999" else "000000"), expected=409)
    call(staff, "POST", "/staff/pickup/check", pickup)
    assert call(customer, "GET", f"/orders/{order_id}")["status"] == "READY_FOR_PICKUP"
    call(staff, "POST", "/staff/pickup/confirm", pickup)
    call(staff, "POST", "/staff/pickup/confirm", pickup, expected=409)
    call(customer, "POST", f"/orders/{order_id}/review", {"score": 5, "content": "Great cake"})
    call(customer, "POST", f"/orders/{order_id}/review", {"score": 5}, expected=409)
    assert call(customer, "GET", f"/orders/{order_id}/timeline")["reviews"][0]["score"] == 5

    cancelled = call(customer, "POST", "/orders", draft())
    cancel_id = cancelled["id"]
    call(customer, "POST", f"/orders/{cancel_id}/pay", {"requestNo": str(uuid.uuid4()), "success": True})
    for _ in range(2):
        result = call(customer, "POST", f"/orders/{cancel_id}/cancel", {"reason": "Plans changed"})
        assert result["payStatus"] == "REFUNDED"
    assert sql("SELECT COUNT(*) FROM payment_record WHERE order_id=%s AND action='REFUND'", (cancel_id,))[0][0] == 1
    assert sql("SELECT used_count FROM pickup_slot WHERE id=%s", (slot["id"],))[0][0] == 1
    expired = call(customer, "POST", "/orders", draft())
    sql("UPDATE cake_order SET expires_at=DATE_SUB(NOW(),INTERVAL 1 MINUTE) WHERE id=%s", (expired["id"],))
    assert call(customer, "POST", f"/orders/{expired['id']}/pay", {"requestNo": str(uuid.uuid4()), "success": True})["status"] == "CANCELLED"

    # Independent customers race for the last slot: exactly one reservation succeeds.
    last_slot = call(admin, "POST", "/admin/slots", {"date": tomorrow, "startTime": "16:00", "endTime": "17:00", "capacity": 1, "enabled": True})
    concurrent = [(customer, draft(customer, last_slot["id"])), (outsider, draft(outsider, last_slot["id"]))]
    with ThreadPoolExecutor(max_workers=2) as executor:
        results = list(executor.map(lambda pair: pair[0].post(base + "/orders", json=pair[1], timeout=20), concurrent))
    assert sorted(r.status_code for r in results) == [200, 409], [(r.status_code, r.text[:200]) for r in results]
    assert sql("SELECT used_count FROM pickup_slot WHERE id=%s", (last_slot["id"],))[0][0] == 1
    # Stale quotes must not create an order after a price change.
    stale = draft()
    sql("UPDATE cake_option SET price=price+1 WHERE id=%s", (size_id,))
    call(customer, "POST", "/orders", stale, expected=409)
    call(customer, "PATCH", "/me", {"nickname": "Updated buyer", "pickupName": "Pickup contact", "pickupPhone": "13900000005"})
    assert call(customer, "GET", "/me")["pickupName"] == "Pickup contact"
    call(staff, "POST", "/staff/handovers", {"note": "All checked", "checks": ["已核对待处理订单", "已确认待取货及逾期订单", "已整理制作区和交班事项"]})
    call(admin, "PATCH", f"/admin/accounts/{staff_id}/status", {"enabled": False, "reason": "Shift finished"})
    call(staff, "GET", "/staff/orders", expected=401)
    # Administrative screens: schedules, persisted images, announcements, audit and reports.
    next_day = (date.today() + timedelta(days=2)).isoformat()
    copied = call(admin, "POST", "/admin/slots/copy", {"source": tomorrow, "targets": [next_day]})
    assert len(copied) == 2
    call(admin, "POST", "/admin/slots/copy", {"source": tomorrow, "targets": [next_day]}, expected=409)
    call(admin, "PUT", f"/admin/booking-days/{tomorrow}/status", {"enabled": False})
    call(customer, "POST", "/orders", draft(), expected=409)
    call(admin, "PUT", f"/admin/booking-days/{tomorrow}/status", {"enabled": True})
    call(admin, "PUT", f"/admin/slots/{slot['id']}", {"date": tomorrow, "startTime": "13:00", "endTime": "14:00", "capacity": 20, "enabled": True}, expected=409)
    new_category = call(admin, "POST", "/admin/categories", {"name": "Verification category", "enabled": True, "sortNo": 99})
    product = call(admin, "POST", "/admin/cakes", {"name": "Verification cake", "categoryId": new_category["id"], "active": False, "sortNo": 99})
    pid = product["id"]
    options = [{"kind": "SIZE", "name": "8 寸", "price": 200, "enabled": True, "sortNo": 0},
               {"kind": "SIZE", "name": "6 寸", "price": 100, "enabled": False, "sortNo": 1},
               {"kind": "FLAVOR", "name": "Vanilla", "price": 0, "enabled": True, "sortNo": 2},
               {"kind": "EXTRA", "name": "Fruit", "price": 12, "enabled": True, "sortNo": 3}]
    saved_options = call(admin, "PUT", f"/admin/cakes/{pid}/options", {"options": options})
    image_bytes = (ROOT / "frontend/public/images/mango-pomelo.jpg").read_bytes()
    uploaded = call(admin, "POST", f"/admin/cakes/{pid}/images", files={"file": ("cake.jpg", image_bytes, "image/jpeg")})
    response = guest.get(base.removesuffix("/api") + uploaded["url"], timeout=10)
    assert response.status_code == 200 and response.content == image_bytes, "Uploaded file cannot be served"
    call(admin, "POST", f"/admin/cakes/{pid}/images", files={"file": ("fake.jpg", b"not-an-image", "image/jpeg")}, expected=400)
    call(admin, "PUT", f"/admin/cakes/{pid}/cover", {"url": uploaded["url"]})
    call(admin, "PATCH", f"/admin/cakes/{pid}/status", {"enabled": True})
    new_cake = call(guest, "GET", f"/cakes/{pid}")
    assert new_cake["sortNo"] == 99
    active_size = next(o["id"] for o in saved_options if o["kind"] == "SIZE" and o["enabled"])
    flavor = next(o["id"] for o in saved_options if o["kind"] == "FLAVOR")
    extra = next(o["id"] for o in saved_options if o["kind"] == "EXTRA")
    disabled_size = next(o["id"] for o in saved_options if o["kind"] == "SIZE" and not o["enabled"])
    q = call(customer, "POST", "/orders/quote", {"cakeId": pid, "sizeOptionId": active_size, "optionIds": [flavor, extra]})
    assert q["amount"] == 212
    call(customer, "POST", "/orders/quote", {"cakeId": pid, "sizeOptionId": disabled_size, "optionIds": [flavor]}, expected=409)
    call(customer, "POST", "/orders/quote", {"cakeId": pid, "sizeOptionId": active_size, "optionIds": []}, expected=400)
    call(customer, "POST", "/orders/quote", {"cakeId": pid, "sizeOptionId": active_size, "optionIds": [flavor, extra, extra]}, expected=400)
    notice = {"title": "Today notice", "content": "Plain text <script>safe</script>", "published": True, "pinned": True,
              "startAt": date.today().isoformat()+"T00:00:00", "endAt": tomorrow+"T23:00:00"}
    published = call(admin, "POST", "/admin/notices", notice)
    assert any(n["id"] == published["id"] for n in call(guest, "GET", "/notices"))
    call(admin, "PUT", f"/admin/notices/{published['id']}", dict(notice, startAt=tomorrow+"T00:00:00"))
    assert all(n["id"] != published["id"] for n in call(guest, "GET", "/notices"))
    today = date.today().isoformat()
    report = call(admin, "GET", f"/admin/reports/analytics?from={today}&to={next_day}")
    assert len(report["days"]) == 3 and report["completedOrders"] == 1
    assert report["salesAmount"] == order["price"] and report["refundAmount"] == order["price"]
    assert report["days"][-1]["salesAmount"] == 0
    assert call(admin, "GET", "/admin/reports/summary")["orderCount"] == sql("SELECT COUNT(*) FROM cake_order WHERE DATE(created_at)=CURRENT_DATE")[0][0]
    logs = call(admin, "GET", "/admin/logs?size=100")["items"]
    assert any(l["result"] == "FAILED" and l["reason"] for l in logs)
    assert all("password" not in ((l["beforeData"] or "")+(l["afterData"] or "")).lower() for l in logs)
    assert guest.get(base.removesuffix("/api")+"/", timeout=10).status_code == 200, "Packaged website is missing"
    # CSRF protection must reject mutations even when an authenticated cookie is supplied.
    saved_header = admin.headers.pop("X-XSRF-TOKEN", None)
    assert admin.post(base+"/admin/categories", json={"name": "Forbidden", "enabled": True}, timeout=10).status_code == 403
    if saved_header:
        admin.headers["X-XSRF-TOKEN"] = saved_header
    # Multi-image ordering and public reviews.
    second_image = call(admin, "POST", f"/admin/cakes/{pid}/images", files={"file": ("second.jpg", image_bytes, "image/jpeg")})
    gallery = call(admin, "GET", f"/admin/cakes/{pid}/images")
    call(admin, "PUT", f"/admin/cakes/{pid}/images/order", {"ids": [image["id"] for image in reversed(gallery)]})
    assert call(guest, "GET", f"/cakes/{pid}")["image"] == second_image["url"]
    call(admin, "DELETE", f"/admin/cakes/{pid}/images/{second_image['id']}")
    assert call(guest, "GET", f"/cakes/{cake_id}/reviews")["total"] == 1
    listing = call(customer, "GET", "/orders?page=0&size=1")
    assert len(listing["items"]) == 1 and listing["total"] > 1
    # Concurrent identical requests must create exactly one order.
    same = draft()
    with ThreadPoolExecutor(max_workers=2) as executor:
        duplicates = list(executor.map(lambda _: customer.post(base+"/orders", json=same, timeout=20), range(2)))
    assert all(r.status_code == 200 for r in duplicates), [(r.status_code,r.text[:200]) for r in duplicates]
    assert len({r.json()["data"]["id"] for r in duplicates}) == 1
    # Background expiry must work without the customer opening or paying the order.
    expiring = call(customer, "POST", "/orders", draft())
    sql("UPDATE cake_order SET expires_at=DATE_SUB(NOW(),INTERVAL 1 MINUTE) WHERE id=%s", (expiring["id"],))
    for _ in range(40):
        if sql("SELECT status FROM cake_order WHERE id=%s", (expiring["id"],))[0][0] == "CANCELLED":
            break
        time.sleep(1)
    else:
        raise AssertionError("Scheduled expiry failed to release the order")
    # Restart the Java server: business data and uploaded images must survive.
    process.terminate()
    process.wait(timeout=15)
    process = subprocess.Popen(["java", "-jar", str(artifact)], cwd=ROOT / "backend", env=env, stdout=log,
                               stderr=subprocess.STDOUT, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
    for _ in range(90):
        try:
            if requests.get(base+"/health", timeout=1).status_code == 200:
                break
        except requests.RequestException:
            pass
        time.sleep(1)
    customer = client("13900000002")
    assert call(customer, "GET", f"/orders/{order_id}")["status"] == "COMPLETED"
    assert guest.get(base.removesuffix("/api")+uploaded["url"], timeout=10).content == image_bytes
    if os.environ.get("VERIFY_BROWSER") == "1":
        session_path = ROOT / "backend/target/browser-session.json"
        session_path.write_text(json.dumps({"url": base.removesuffix("/api"), "password": password,
                                           "adminPhone": "13900000001", "customerPhone": "13900000002",
                                           "staffPhone": phone, "staffPassword": created["temporaryPassword"]}), encoding="utf-8")
        marker = ROOT / "backend/target/browser-done"
        if marker.exists():
            marker.unlink()
        print("READY: isolated website available for browser verification", flush=True)
        for _ in range(1800):
            if marker.exists():
                break
            time.sleep(1)
        session_path.unlink(missing_ok=True)
    print(f"PASS: {checks} HTTP assertions; lifecycle, permissions, snapshots, refunds, concurrency, admin operations and restart persistence verified.")
finally:
    process.terminate()
    try:
        process.wait(timeout=15)
    except subprocess.TimeoutExpired:
        process.kill()
        process.wait()
    log.close()
    with connection.cursor() as cursor:
        cursor.execute(f"DROP DATABASE `{schema}`")
    connection.close()
