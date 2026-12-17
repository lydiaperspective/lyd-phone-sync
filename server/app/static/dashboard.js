"use strict";
const $ = (id) => document.getElementById(id);
let token = sessionStorage.getItem("lyd_dashboard_token");
let email = sessionStorage.getItem("lyd_dashboard_email") || "";
let recoveredKey = null;
let currentContacts = [];

function show(id, visible) { $(id).classList.toggle("hidden", !visible); }
function setError(id, message) { $(id).textContent = message || ""; }
function bytesLabel(value) {
  if (value < 1024) return value + " B";
  const units = ["KB", "MB", "GB", "TB"];
  let amount = value, index = -1;
  do { amount /= 1024; index++; } while (amount >= 1024 && index < units.length - 1);
  return amount.toFixed(1) + " " + units[index];
}
function dateLabel(value) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "Unknown date" : date.toLocaleString();
}
async function api(path, options = {}) {
  const response = await fetch(path, {
    ...options,
    headers: { ...(options.headers || {}), ...(token ? { Authorization: "Bearer " + token } : {}) },
    cache: "no-store"
  });
  if (response.status === 401) {
    logout(false);
    throw new Error("Your session expired. Please log in again.");
  }
  if (!response.ok) {
    let message = "Request failed (" + response.status + ")";
    try { message = (await response.json()).detail || message; } catch (_) {}
    throw new Error(message);
  }
  return response;
}
async function login(event) {
  event.preventDefault();
  setError("login-error", "");
  const button = $("login-form").querySelector("button");
  button.disabled = true;
  try {
    const response = await fetch("/api/v1/account/login", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email: $("email").value.trim(), password: $("password").value }),
      cache: "no-store"
    });
    const data = await response.json();
    if (!response.ok) throw new Error(data.detail || "Unable to log in");
    token = data.account_token;
    email = data.email;
    sessionStorage.setItem("lyd_dashboard_token", token);
    sessionStorage.setItem("lyd_dashboard_email", email);
    $("password").value = "";
    await enterDashboard();
  } catch (error) {
    setError("login-error", error.message || "Unable to log in");
  } finally { button.disabled = false; }
}
async function logout(revoke = true) {
  const oldToken = token;
  if (revoke && oldToken) {
    try {
      await fetch("/api/v1/account/logout", {
        method: "POST", headers: { Authorization: "Bearer " + oldToken }, cache: "no-store"
      });
    } catch (_) {}
  }
  token = null; email = ""; recoveredKey = null; currentContacts = [];
  sessionStorage.removeItem("lyd_dashboard_token");
  sessionStorage.removeItem("lyd_dashboard_email");
  $("recovery-code").value = ""; $("recovery-bundle").value = "";
  $("contacts-list").replaceChildren();
  show("decrypted-panel", false); show("dashboard", false); show("login-panel", true); show("logout", false);
}
async function enterDashboard() {
  show("login-panel", false); show("dashboard", true); show("logout", true);
  $("account-email").textContent = email;
  await loadProfiles();
}
function element(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined) node.textContent = text;
  return node;
}
async function loadProfiles() {
  setError("dashboard-error", "");
  $("profiles").replaceChildren(element("p", "muted", "Loading profiles…"));
  try {
    const response = await api("/api/v1/account/profiles");
    const profiles = await response.json();
    $("profile-count").textContent = String(profiles.length);
    $("profiles").replaceChildren();
    let totalBackups = 0, totalBytes = 0;
    if (!profiles.length) $("profiles").append(element("p", "muted", "No profiles have been created on this account yet."));
    for (const profile of profiles) {
      const card = element("article", "panel profile");
      const heading = element("div", "welcome");
      const title = element("div");
      title.append(element("h3", "", profile.name), element("p", "muted", profile.device_name + (profile.device_revoked ? " · device revoked" : " · active device")));
      heading.append(title, element("span", "pill", "Profile"));
      card.append(heading, element("p", "fine", "Created " + dateLabel(profile.created_at)));
      const backupArea = element("div", "backup-list");
      const backupResponse = await api("/api/v1/account/profiles/" + encodeURIComponent(profile.id) + "/backups");
      const backups = await backupResponse.json();
      totalBackups += backups.length;
      for (const backup of backups) {
        totalBytes += backup.size_bytes;
        const row = element("div", "backup-row");
        const info = element("div");
        info.append(element("strong", "", backup.category + " · version " + backup.version),
          element("p", "fine", bytesLabel(backup.size_bytes) + " · " + dateLabel(backup.created_at)),
          element("p", "hash", "SHA-256 " + backup.sha256));
        row.append(info);
        const actions = element("div", "actions");
        const download = element("button", "secondary", "Download encrypted");
        download.type = "button";
        download.addEventListener("click", () => downloadBackup(profile, backup));
        actions.append(download);
        if (backup.category === "contacts" || backup.category === "app-inventory") {
          const decrypt = element("button", "", backup.category === "contacts" ? "View contacts" : "View installed apps");
          decrypt.type = "button";
          decrypt.addEventListener("click", () => decryptBackup(profile, backup));
          actions.append(decrypt);
        }
        row.append(actions); backupArea.append(row);
      }
      if (!backups.length) backupArea.append(element("p", "muted", "No synced backups yet."));
      card.append(backupArea); $("profiles").append(card);
    }
    $("backup-count").textContent = String(totalBackups);
    $("storage-total").textContent = bytesLabel(totalBytes);
  } catch (error) {
    $("profiles").replaceChildren();
    setError("dashboard-error", error.message || "Unable to load account backups");
  }
}
async function getBackup(profile, backup) {
  const response = await api("/api/v1/account/profiles/" + encodeURIComponent(profile.id) +
    "/backups/" + encodeURIComponent(backup.category) + "/" + backup.version);
  return new Uint8Array(await response.arrayBuffer());
}
async function downloadBackup(profile, backup) {
  try {
    const bytes = await getBackup(profile, backup);
    const url = URL.createObjectURL(new Blob([bytes], { type: "application/octet-stream" }));
    const link = document.createElement("a");
    link.href = url; link.download = backup.category + "-" + backup.version + ".blob";
    document.body.append(link); link.click(); link.remove(); URL.revokeObjectURL(url);
  } catch (error) { setError("dashboard-error", error.message); }
}
function decodeBase64Url(value) {
  const padded = value.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - value.length % 4) % 4);
  const raw = atob(padded);
  return Uint8Array.from(raw, ch => ch.charCodeAt(0));
}
async function restoreKey(bundle, code) {
  const fields = bundle.trim().split(".");
  if (fields.length !== 5 || fields[0] !== "lyd-recovery-v1") throw new Error("Unsupported recovery bundle format");
  const iterations = Number(fields[1]);
  if (!Number.isInteger(iterations) || iterations < 100000 || iterations > 2000000) throw new Error("Invalid recovery bundle work factor");
  const salt = decodeBase64Url(fields[2]), nonce = decodeBase64Url(fields[3]), wrapped = decodeBase64Url(fields[4]);
  const codeBytes = decodeBase64Url(code.trim());
  if (codeBytes.length !== 32 || salt.length !== 16 || nonce.length !== 12 || wrapped.length !== 48) throw new Error("Recovery code or bundle is invalid");
  const material = await crypto.subtle.importKey("raw", new TextEncoder().encode(code.trim()), "PBKDF2", false, ["deriveKey"]);
  const wrappingKey = await crypto.subtle.deriveKey(
    { name: "PBKDF2", salt, iterations, hash: "SHA-256" }, material,
    { name: "AES-GCM", length: 256 }, false, ["decrypt"]
  );
  const rawKey = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: nonce, additionalData: new TextEncoder().encode("lyd-phone-sync|recovery-bundle|v1"), tagLength: 128 },
    wrappingKey, wrapped
  );
  return crypto.subtle.importKey("raw", rawKey, { name: "AES-GCM" }, false, ["decrypt"]);
}
async function decryptBackup(profile, backup) {
  setError("dashboard-error", "");
  try {
    if (!window.crypto || !crypto.subtle) throw new Error("This browser does not support secure local decryption. Use a modern browser over HTTPS.");
    if (!$("recovery-bundle").value.trim() || !$("recovery-code").value.trim()) throw new Error("Enter both your recovery bundle and recovery code first.");
    recoveredKey = await restoreKey($("recovery-bundle").value, $("recovery-code").value);
    const bytes = await getBackup(profile, backup);
    if (bytes.length < 32 || String.fromCharCode(...bytes.slice(0, 4)) !== "LYD1") throw new Error("Unknown or truncated encrypted backup format");
    const nonce = bytes.slice(4, 16), ciphertext = bytes.slice(16);
    const category = backup.category;
    if (category !== "contacts" && category !== "app-inventory") throw new Error("This dashboard cannot display that backup category yet.");
    const decryptWithVersion = (version) => crypto.subtle.decrypt(
      { name: "AES-GCM", iv: nonce, additionalData: new TextEncoder().encode("lyd-phone-sync|payload|v1|"+category+"|"+version), tagLength: 128 },
      recoveredKey, ciphertext
    );
    let plaintext;
    try {
      plaintext = await decryptWithVersion(backup.version);
    } catch (error) {
      // Older app builds authenticated every contacts payload as version 1.
      // Retain read compatibility while new builds bind AAD to the stored version.
      if (category !== "contacts" || backup.version === 1 || error.name !== "OperationError") throw error;
      plaintext = await decryptWithVersion(1);
    }
    const data = JSON.parse(new TextDecoder().decode(plaintext));
    if (data.format !== 1) throw new Error("Unsupported backup data format");
    if (category === "contacts") {
      if (!Array.isArray(data.contacts)) throw new Error("Unsupported contacts backup data");
      currentContacts = data.contacts;
      renderContacts(profile, backup, currentContacts);
    } else {
      if (!Array.isArray(data.apps)) throw new Error("Unsupported installed-app backup data");
      renderApps(profile, backup, data.apps);
    }
    $("recovery-code").value = "";
  } catch (error) {
    recoveredKey = null;
    setError("dashboard-error", error.name === "OperationError" ? "Decryption failed. Check that the recovery bundle, recovery code and backup version belong together." : (error.message || "Unable to decrypt backup"));
  }
}
function renderApps(profile, backup, apps) {
  $("decrypted-title").textContent = profile.name + " · Installed apps (" + apps.length + ")";
  const list = $("contacts-list"); list.replaceChildren();
  if (!apps.length) list.append(element("p", "muted", "No launcher-visible apps in this backup."));
  for (const app of apps) {
    const item = element("article", "contact");
    item.append(element("strong", "", app.display_name || "Unnamed app"));
    item.append(element("p", "fine", "Package ID: " + (app.package_id || "Unknown")));
    item.append(element("p", "fine", "Installed from: " + (app.install_source_name || app.install_source_package || "Unknown")));
    if (app.install_source_package) item.append(element("p", "fine", "Installer package: " + app.install_source_package));
    list.append(item);
  }
  show("decrypted-panel", true);
  $("decrypted-panel").scrollIntoView({ behavior: "smooth", block: "start" });
}
function renderContacts(profile, backup, contacts) {
  $("decrypted-title").textContent = profile.name + " · Contacts (" + contacts.length + ")";
  const list = $("contacts-list"); list.replaceChildren();
  if (!contacts.length) list.append(element("p", "muted", "No contacts in this backup."));
  for (const contact of contacts) {
    const item = element("article", "contact");
    item.append(element("strong", "", contact.display_name || "Unnamed contact"));
    for (const number of (contact.phone_numbers || [])) item.append(element("p", "fine", number));
    list.append(item);
  }
  show("decrypted-panel", true);
  $("decrypted-panel").scrollIntoView({ behavior: "smooth", block: "start" });
}
$("login-form").addEventListener("submit", login);
$("logout").addEventListener("click", () => { logout(true); });
$("refresh").addEventListener("click", loadProfiles);
$("clear-decrypted").addEventListener("click", () => {
  recoveredKey = null; currentContacts = [];
  $("contacts-list").replaceChildren(); show("decrypted-panel", false);
});
window.addEventListener("pagehide", () => { recoveredKey = null; currentContacts = []; });
if (token) enterDashboard().catch(() => logout(false));
