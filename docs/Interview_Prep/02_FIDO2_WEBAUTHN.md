# TrustAuth 2.0 — FIDO2 / WebAuthn Deep Dive
### Interview Preparation | DOC 2 of 9

> **Tone:** FAANG/WITCH level. Every answer should show you understand the *why*, not just the *what*.

---

## Table of Contents
1. [What is FIDO2 / WebAuthn — Simple to Technical](#1-what-is-fido2)
2. [Registration Flow — Full Walkthrough](#2-registration-flow)
3. [Login (Assertion) Flow — Full Walkthrough](#3-login-assertion-flow)
4. [Key Concepts Deep Dive](#4-key-concepts)
5. [Sign Counter — The Credential Clone Detector](#5-sign-counter)
6. [Passkey vs Security Key Mode](#6-passkey-vs-security-key)
7. [WebAuthn4J — What It Does and Doesn't Do](#7-webauthn4j)
8. [Redis Challenge Store — Why Not DB?](#8-redis-challenge-store)
9. [FIDO2 in Multi-Tenant Context](#9-multi-tenant-fido2)
10. [FAANG/WITCH Interview Q&A — 20 Questions](#10-interview-qa)
11. [Topics to Study on YouTube](#11-youtube-topics)

---

## 1. What is FIDO2 / WebAuthn — Simple to Technical

### Simple (30-second explanation)
FIDO2 is a standard for passwordless login. Instead of typing a password, your device uses a
cryptographic key pair — private key stays on your device, public key is stored on the server.
Authentication is a challenge-response: the server sends a random challenge, the device signs it
with the private key, the server verifies the signature with the stored public key.

### Analogy
> "Think of a padlock with a unique key. The server gives you a padlock (challenge). You lock it
> with your key (sign with private key). Only you can lock it, and everyone can verify it's locked
> correctly using the public key — but nobody can open it without your private key."

### Technical Layers
```
FIDO2 = CTAP2 (Client-to-Authenticator Protocol) + WebAuthn (W3C Web API)
                      │                                      │
          How browser talks to                    How JS app requests
          authenticator (YubiKey,                 the browser to do
          Touch ID, Face ID)                      WebAuthn operations
```

- **Authenticator** — any device that generates and stores key pairs (phone biometrics, hardware key, platform TPM)
- **Relying Party (RP)** — the server validating the assertion (TrustAuth in our case)
- **Challenge** — 32 bytes of random data, one-time use, prevents replay attacks
- **Attestation** — during registration, the authenticator proves what hardware it is (we use `"none"` attestation — don't care about hardware metadata)
- **Assertion** — during login, the authenticator proves it controls the private key for a registered credential

### Key Data Formats
- **CBOR** — Concise Binary Object Representation. Authenticators use CBOR, not JSON. WebAuthn4J handles all CBOR parsing.
- **COSE** — CBOR Object Signing and Encryption. The public key format in WebAuthn.
- **Base64URL** — All binary data is transmitted as Base64 URL-safe encoding (no `+` or `/`).

---

## 2. Registration Flow — Full Walkthrough

### Step 1: `POST /api/v1/fido2/register/options`

**Client sends:** `{username, mode}`

**Server does:**
```java
// 1. Look up (or auto-create) the user
User user = userService.getByUsername(request.getUsername());

// 2. Generate a cryptographically secure 32-byte challenge
byte[] challengeBytes = new byte[32];
new SecureRandom().nextBytes(challengeBytes);

// 3. Store challenge in Redis with TTL
//    Key format: {tenantId}:fido2:challenge:{challengeId}
//    Value: userId + ":" + base64url(challenge)
fido2ChallengeService.storeChallenge(
    TenantKeyPrefix.key("fido2", "challenge", challengeId),
    userId + ":" + base64url(challengeBytes),
    Duration.ofMinutes(fido2Properties.getChallengeTtlMinutes())
);
```

**Server returns:**
```json
{
  "challengeId": "uuid-for-this-challenge",
  "rpId": "trustauth.dev",
  "rpName": "TrustAuth Platform",
  "userId": "base64url(userId)",
  "username": "nikita@company.com",
  "challenge": "base64url(32 random bytes)",
  "timeout": 60000,
  "attestation": "none",
  "authenticatorSelection": {
    "userVerification": "required",
    "residentKey": "required",
    "authenticatorAttachment": "platform"
  }
}
```

**Client does (browser WebAuthn API):**
```javascript
const credential = await navigator.credentials.create({ publicKey: options });
```
The browser asks the user to authenticate (Touch ID, Face ID, PIN), then:
- Generates an EC P-256 or RSA-2048 key pair inside the authenticator
- Creates an attestation object (CBOR-encoded)
- Returns `clientDataJSON` + `attestationObject`

### Step 2: `POST /api/v1/fido2/register/verify`

**Server does:**
```java
// 1. GET and DELETE challenge from Redis (one-time use)
String redisVal = fido2ChallengeService.getAndDeleteChallenge(key);
// → if null: challenge expired or already used → 400

// 2. Parse userId + challenge bytes from Redis value
UUID userId = UUID.fromString(parts[0]);
byte[] challengeBytes = Base64.getUrlDecoder().decode(parts[1]);

// 3. Build ServerProperty (RP identity + challenge + origin)
ServerProperty serverProperty = new ServerProperty(
    new Origin("https://trustauth.dev"),
    "trustauth.dev",                    // rpId
    new DefaultChallenge(challengeBytes),
    null                                // tokenBinding (not used)
);

// 4. WebAuthn4J parses and validates the attestation
registrationData = webAuthnManager.parse(registrationRequest);
webAuthnManager.validate(registrationData, registrationParameters);
// Validates: origin matches, challenge matches, rpId hash matches,
//            user verification performed, attestation signature

// 5. Extract COSE public key → serialize to Base64 → store in DB
AttestedCredentialData credData = registrationData.getAttestationObject()
    .getAuthenticatorData().getAttestedCredentialData();
credential.setPublicKey(base64(objectConverter.getCborConverter()
    .writeValueAsBytes(credData.getCOSEKey())));

// 6. Detect passkey mode from credProps extension
boolean isPasskey = extensions.getCredProps().getRk(); // rk = resident key

// 7. Save Fido2Credential to tenant DB
fido2CredentialRepository.save(credential);

// 8. Publish event → Outbox → Kafka
eventPublisher.publishFido2CredentialRegistered(userId, credentialId);
```

**What's stored in DB (`fido2_credentials` table):**

| Field | Type | What |
|-------|------|------|
| `credential_id` | `BYTEA` | Raw bytes, globally unique identifier for this credential |
| `public_key` | `TEXT` | Base64-encoded CBOR-serialized COSE public key |
| `sign_count` | `BIGINT` | Initial value from authenticator (usually 0) |
| `aaguid` | `VARCHAR` | Authenticator AAGUID — identifies the authenticator model |
| `transports` | `TEXT` | e.g. `[internal, hybrid]` — how the authenticator can be reached |
| `is_passkey` | `BOOLEAN` | True if it's a discoverable credential (can be used without username) |
| `device_name` | `VARCHAR` | Human-readable name the user gives this credential |
| `is_revoked` | `BOOLEAN` | Soft delete — revoked credentials are excluded from login |

---

## 3. Login (Assertion) Flow — Full Walkthrough

### Step 1: `POST /api/v1/fido2/login/options`

**Two modes:**
1. **Username-based:** User types username → server returns `allowCredentials` list (credential IDs for that user)
2. **Passkey discovery:** No username → empty `allowCredentials` → browser shows all registered passkeys for this RP

```java
// Username provided:
List<Fido2Credential> credentials =
    fido2CredentialRepository.findByUserIdAndIsRevokedFalse(user.getId());
// → serialize to [{id: base64url(credentialId), type: "public-key", transports: [...]}]

// Passkey discovery (no username):
challengeUserId = "passkey-discovery";
allowCredentials = List.of(); // browser shows all
```

### Step 2: `POST /api/v1/fido2/login/verify`

**Full server-side flow:**
```
1. GeoLookup(ipAddress)         → MaxMind GeoLite2 → {lat, lon, country, city}
2. DeviceFingerprint.compute()  → SHA-256(userAgent + acceptLanguage + acceptEncoding + ip)
3. Redis GET+DELETE challenge    → userId + challengeBytes (or null → 400)
4. Handle passkey discovery:
   if challengeUserId == "passkey-discovery":
     userId = base64url_decode(request.userHandle) → UUID
5. Load Fido2Credential by credentialId (bytes)
6. Cross-check credential.userId == userId (ownership verification)
7. Reconstruct Authenticator from COSE key:
   CBOR deserialize stored publicKey → COSEKey
   AuthenticatorImpl(atteCredData, null, storedSignCount)
8. WebAuthn4J.validate() → verifies:
   - clientDataJSON.type == "webauthn.get"
   - clientDataJSON.challenge matches stored challenge
   - clientDataJSON.origin is in allowedOrigins
   - authenticatorData.rpIdHash == SHA-256(rpId)
   - userVerification flag set (UV bit in authenticatorData.flags)
   - Cryptographic signature verification using stored COSE public key
9. Sign counter check:
   if responseSignCount > 0 && stored.signCount > 0:
     if responseSignCount <= stored.signCount → SignCounterViolationException
   stored.signCount = responseSignCount (update)
10. userService.resetFailedAttempts(userId)
11. persistLoginHistory(success=true, geo data)
12. RiskEngine.evaluate(userId, ip, deviceFingerprint, geo)
13. Update loginHistory with risk score + level
14. PolicyEngine.evaluate("LOGIN", riskLevel, factors, tenantId)
15. Based on decision:
    ALLOW   → AuthService.issueTokens() → JWT + RefreshToken
    STEP_UP → TotpService.generateChallenge() → mfaToken (Redis)
    BLOCK   → PolicyBlockException → 403 RFC 7807
16. publishEvent (LOGIN_SUCCESS / MFA_TRIGGERED / POLICY_BLOCK) → Outbox
```

---

## 4. Key Concepts Deep Dive

### clientDataJSON
JSON object created by the browser, containing:
```json
{
  "type": "webauthn.get",
  "challenge": "base64url(challenge)",
  "origin": "https://trustauth.dev",
  "crossOrigin": false
}
```
Its SHA-256 hash is included in the `authenticatorData` and signed. Any tampering invalidates the signature.

### authenticatorData
Binary structure (CBOR) containing:
- `rpIdHash` (32 bytes): SHA-256 of the RP ID — binds the assertion to a specific RP
- `flags` (1 byte): UP (User Present), UV (User Verified), AT (Attested Data present)
- `signCount` (4 bytes): monotonically increasing counter
- AAGUID + credentialId + COSE public key (registration only)

### Signature Verification
```
verifiedData = authenticatorData || SHA256(clientDataJSON)
verify(signature, verifiedData, publicKey)
```
WebAuthn4J does this for us, but you should understand what's being verified.

### AAGUID
Authenticator Attestation GUID — identifies the authenticator *model* (not instance). Used for
attestation policies (e.g., "only allow YubiKey 5C"). TrustAuth currently accepts any AAGUID.

---

## 5. Sign Counter — The Credential Clone Detector

**Purpose:** Detect if a physical authenticator has been cloned.

**How it works:**
- Each authentication, the authenticator increments a counter
- Server stores the last known counter value
- If the response counter ≤ stored counter, the credential may be cloned

**Our implementation:**
```java
// Only enforce if BOTH sides have non-zero counters
if (responseSignCount > 0 && stored.getSignCount() > 0) {
    if (responseSignCount <= stored.getSignCount()) {
        throw new SignCounterViolationException("possible credential clone");
    }
}
stored.setSignCount(responseSignCount);
```

**Why we skip enforcement when either is 0:**
- iCloud Keychain, Google Password Manager, and Microsoft Hello all return `signCount = 0`
- These platforms sync credentials across devices — a counter per-device would conflict
- Strict enforcement blocks the majority of real-world passkey users
- The WebAuthn spec allows `signCount = 0` to mean "counter not supported"

**Interview talking point:**
> "This was a deliberate trade-off. Strict sign counter enforcement would block Apple and Google
> passkey users — the vast majority of FIDO2 users. The risk of skipping enforcement is that a
> credential clone goes undetected, but this only matters for hardware keys, which do maintain counters.
> Our platform detects hardware key cloning; passkey cloning is mitigated by the platform providers."

---

## 6. Passkey vs Security Key Mode

| Feature | Passkey Mode | Security Key Mode |
|---------|-------------|-------------------|
| `residentKey` | `required` | `discouraged` |
| `authenticatorAttachment` | `platform` (built-in) | `cross-platform` (USB/NFC) |
| `userVerification` | `required` | `preferred` |
| Discovery | Can log in without username | Needs username first |
| Sync | iCloud/Google sync | Physical device only |
| Sign Counter | Usually 0 | Always incremented |

---

## 7. WebAuthn4J — What It Does and Doesn't Do

**WebAuthn4J handles:**
- CBOR parsing of attestation and assertion objects
- All cryptographic signature verification (EC P-256, Ed25519, RSA-PSS)
- ServerProperty validation (origin, rpId, challenge matching)
- Attestation format parsing (none, packed, tpm, android-key, etc.)
- `AuthenticatorImpl` reconstruction from stored credential data

**WebAuthn4J does NOT handle:**
- Challenge storage/retrieval (we use Redis)
- Credential persistence (we use JPA + PostgreSQL)
- Risk evaluation (we build this ourselves)
- HTTP request/response mapping (we build DTOs)
- Token issuance (our `AuthService` handles this)

---

## 8. Redis Challenge Store — Why Not DB?

**Why Redis, not PostgreSQL?**

| Concern | PostgreSQL | Redis |
|---------|-----------|-------|
| TTL enforcement | Needs a cron job | Native `EXPIRE` command |
| Lookup speed | Index scan, μs-ms | In-memory, sub-ms |
| One-time use | Needs UPDATE + DELETE | Atomic GET+DELETE |
| Write on every login attempt | Yes — write to challenge table | Yes — but no JPA overhead |
| Failure mode | Login blocked | Degraded (no FIDO2 if Redis down) |

**Key format:** `{tenantId}:fido2:challenge:{challengeId}`  
**Value:** `{userId}:{base64url(challengeBytes)}`  
**TTL:** 5 minutes (configurable via `trustauth.fido2.challenge-ttl-minutes`)

**Atomic GET+DELETE pattern:**
```java
public String getAndDeleteChallenge(String key) {
    // Redis GETDEL command — atomic: no TOCTOU race
    return redisTemplate.opsForValue().getAndDelete(key);
}
```
This prevents replay attacks — the challenge is deleted the moment it's consumed.

---

## 9. FIDO2 in Multi-Tenant Context

Each tenant has its own FIDO2 configuration stored in the master DB:

| Config | Example | Tenant A | Tenant B |
|--------|---------|----------|----------|
| `rpId` | Domain binding | `company-a.trustauth.dev` | `auth.company-b.com` |
| `rpName` | Display name | "Company A Auth" | "Company B Security" |
| `allowedOrigins` | Origin validation | `https://app.company-a.com` | `https://app.company-b.com` |

**`TenantRelyingPartyResolver`:** Resolves the RP config for the current tenant from `TenantContextHolder.getTenantId()`.

**Why per-tenant RP config matters:**
- A credential registered for `company-a.trustauth.dev` **cannot** be used to authenticate against `company-b.trustauth.dev`
- The `rpIdHash` in `authenticatorData` must match — it's cryptographically bound to the RP ID
- This means tenant isolation is enforced at the cryptographic level, not just at the application level

---

## 10. FAANG/WITCH Interview Q&A — 20 Questions

---

**Q1: What is the difference between attestation and assertion in WebAuthn?**

> **Attestation** happens during **registration**. The authenticator proves what hardware it is —
> it signs the registration data with a device attestation certificate that chains to the
> authenticator manufacturer's root CA. TrustAuth uses `"none"` attestation — we don't verify
> the hardware identity, only the key pair.
>
> **Assertion** happens during **authentication**. The authenticator proves it controls the private
> key for a previously registered credential by signing a challenge with that key. This is what
> we verify on every login.

---

**Q2: How does WebAuthn prevent phishing?**

> The `rpId` (Relying Party ID) is cryptographically bound to the authenticator. When you register
> a credential at `trustauth.dev`, the authenticator stores the SHA-256 of `trustauth.dev` in the
> credential. During assertion, `authenticatorData.rpIdHash` must match `SHA-256(rpId)`.
>
> If a phishing site at `trustauth-fake.evil.com` tries to intercept and replay a WebAuthn login,
> the browser won't allow the assertion because the origin doesn't match. Even if somehow the
> request reaches the server, the rpIdHash in the authenticatorData won't match our RP ID.
> Phishing is structurally impossible, not just policy-blocked.

---

**Q3: What happens if the Redis challenge store is unavailable?**

> FIDO2 authentication fails gracefully with a 503 or 400. The challenge cannot be stored at
> `generateOptions` time, so the response fails. This is an acceptable trade-off: we prefer a
> failed login attempt over a security bypass.
>
> For resilience, we have Resilience4J circuit breakers on the Redis path. If Redis is temporarily
> down, the circuit opens after threshold failures, and the breaker allows periodic probe requests.
> We don't have a fallback for FIDO2 challenges — there's no safe alternative.

---

**Q4: Why do we use `getAndDelete` (GETDEL) for challenge retrieval instead of GET + DEL?**

> GETDEL is atomic. If we used two separate commands — GET, then DEL — there's a race condition
> (TOCTOU: Time of Check, Time of Use). Two concurrent requests with the same challengeId could
> both GET successfully before either DEL runs. Both would proceed with the same challenge bytes,
> which would validate correctly — allowing the same challenge to be used twice.
>
> GETDEL solves this: the challenge is consumed in a single atomic operation. Whichever request
> gets it, the other gets null.

---

**Q5: What is a COSE key and how is it stored?**

> COSE = CBOR Object Signing and Encryption. It's a binary format for cryptographic keys that
> the WebAuthn spec mandates. The authenticator sends the public key in COSE format inside the
> `attestationObject`.
>
> We store it as: `Base64.encode(CborSerializer.serialize(cosEKey))`. On retrieval:
> `CborDeserializer.deserialize(Base64.decode(storedKey)) → COSEKey`.
>
> We can't store it as raw PEM/DER because the key algorithm (EC P-256, Ed25519, RSA-PSS) and
> parameters are embedded in the COSE format. Storing raw bytes and re-serializing preserves all
> this information.

---

**Q6: Why is `userVerification: "required"` important in passkey mode?**

> `userVerification: "required"` means the authenticator **must** verify the user's identity
> (fingerprint, face, PIN) before signing — not just their presence. The UV (User Verified) bit
> in `authenticatorData.flags` must be set.
>
> Without UV, anyone who physically has the device can authenticate. For an auth platform, we
> require UV to ensure authentication proves both **possession** (device) and **inherence**
> (biometric/PIN). This satisfies the "two-factor in one gesture" requirement of most security standards.

---

**Q7: How does passkey discovery work (logging in without typing a username)?**

> When we send an empty `allowCredentials` list in the login options, the browser queries the
> authenticator for all resident credentials (also called discoverable credentials) stored for
> this RP ID. The user sees a list of accounts and picks one.
>
> The authenticator returns a `userHandle` in the assertion response — this is the user ID we
> encoded during registration (`base64url(userId.toString())`). We decode it to get the userId.
>
> In our implementation, when we detect passkey discovery mode (challengeUserId == "passkey-discovery"),
> we parse the userId from the `userHandle` in the assertion response rather than from the challenge.

---

**Q8: What attack does sign counter checking protect against?**

> **Credential cloning** — physically extracting the private key from a hardware authenticator
> and copying it to another device.
>
> If a key is cloned, both devices share the same private key. Both can sign valid assertions.
> The sign counter detects this: counter increments are device-local. If device B cloned from A
> at counter=10, and A authenticates (counter becomes 11), then B authenticates (counter becomes 11
> from B's perspective), the server sees 11 <= 11 (the stored value) and rejects it.
>
> Modern passkeys (iCloud/Google) return counter=0, so this check is skipped for them.

---

**Q9: What does `authenticatorAttachment: "platform"` mean vs `"cross-platform"`?**

> - **`"platform"`**: Built-in authenticator — the device's own biometric (Touch ID, Face ID,
>   Windows Hello). Cannot be moved. This is for passkeys.
>
> - **`"cross-platform"`**: Roaming authenticator — a hardware key like YubiKey connected via
>   USB, NFC, or Bluetooth. Can be used on multiple devices. This is for security keys.
>
> We check the requested `mode` in the registration options request to select the right config.

---

**Q10: How is the FIDO2 credential tied to a specific user in the multi-tenant model?**

> Three levels of binding:
> 1. **Database level:** `fido2_credentials.user_id` FK to `users.id` — stored in the **tenant's** database, so it's already tenant-scoped.
> 2. **Cryptographic level:** The credential ID is bound to the RP ID (`rpId`). A credential registered for tenant A's RP ID cannot authenticate against tenant B's RP ID — the `rpIdHash` won't match.
> 3. **Application level:** During assertion, we verify `stored.getUser().getId().equals(userId)` — the credential must belong to the user who initiated the login.

---

**Q11: What's the difference between `credentialId` and `userId` in WebAuthn?**

> - **`credentialId`**: A unique identifier for a specific key pair on a specific authenticator. One user can have many credential IDs (one per device). It's a raw byte array, globally unique by spec.
> - **`userId`**: The application's identifier for the user. In WebAuthn, it's called `userHandle`. It's stored on the authenticator alongside the credential (for discoverable credentials) so the authenticator can return it during passkey discovery login.

---

**Q12: How would you scale the FIDO2 challenge store for 10M concurrent users?**

> Redis Cluster with consistent hashing. Each challenge TTL is 5 minutes, so the working set at
> 10M concurrent is: 10M × ~200 bytes ≈ 2GB — fits comfortably in a 3-node Redis cluster.
>
> Alternatively, replace Redis with a distributed cache like Amazon ElastiCache for Redis, or
> DynamoDB with TTL enabled (serverless, no cluster management).
>
> The key design constraint is that the challenge must be served by the same node that stored it,
> or by a replicated store. With Redis Cluster and consistent hashing on the key, GETDEL operations
> always route to the correct shard.

---

**Q13: What happens if an attacker intercepts the challenge and tries to reuse it?**

> The challenge is consumed on first use (GETDEL is atomic). A second attempt with the same
> `challengeId` will find nothing in Redis — challenge expired or already used → 400 error.
>
> Additionally, the challenge bytes are embedded in `clientDataJSON`, which is signed by the
> authenticator. Without the private key, the attacker can't create a valid signature for those
> challenge bytes. Even if they intercept the signed assertion, they can't replay it because:
> 1. The challenge is deleted after first use
> 2. The signed `clientDataJSON` contains the specific challenge bytes — changing the challengeId
>    invalidates the signature

---

**Q14: Why `attestation: "none"` in TrustAuth?**

> Attestation verifies the hardware model of the authenticator. `"direct"` attestation would
> let us check that the authenticator is a genuine YubiKey, not a software implementation.
>
> We use `"none"` for two reasons:
> 1. We accept all authenticators — phones, hardware keys, biometrics — and don't need to restrict
>    to specific hardware.
> 2. `"direct"` attestation requires the client to send an attestation certificate. Some authenticators
>    (e.g., Android) use batch certificates, raising fingerprinting/privacy concerns. Apple doesn't
>    provide attestation for iCloud Keychain at all.
>
> For high-security environments (e.g., banking requiring YubiKey 5C FIPS), we could add an
> `attestationPolicy` config per tenant that requires specific AAGUIDs.

---

**Q15: How would you add multi-device passkeys (credential syncing across a user's devices)?**

> Passkey syncing is handled by the platform (iCloud Keychain, Google Password Manager). The
> same credential — same private key — is available on all devices in the user's account.
>
> From TrustAuth's perspective, nothing changes: we store one credential per registration. The
> platform ensures all the user's devices share the same private key. The user registers once;
> the platform syncs.
>
> For enterprise use cases where you want a per-device credential (for device-specific logging),
> you'd require `residentKey: "required"` with `authenticatorAttachment: "platform"` and track
> the AAGUID and device name for each credential.

---

**Q16: How does TrustAuth handle credential revocation?**

> Soft delete: `is_revoked = true`. Queries exclude revoked credentials:
> `fido2CredentialRepository.findByUserIdAndIsRevokedFalse(userId)`.
>
> During login, if the credential is revoked: `findByCredentialIdAndIsRevokedFalse(credentialIdBytes)`
> returns empty → `CredentialNotFoundException` → 401.
>
> This is the correct pattern because hard deletion would allow re-registration of the same
> credential ID (violating the uniqueness check). Soft delete lets us maintain an audit trail.

---

**Q17: What's the security implication of storing the COSE public key as a Base64 string vs binary?**

> No security implication — the public key is public by design. Security concerns would be for
> the private key, which never leaves the authenticator.
>
> Storing as Base64 has operational advantages: it's human-readable, can be stored in TEXT columns,
> and is copy-paste debuggable. The alternative (BYTEA) requires special handling in DB clients
> but saves ~33% storage due to Base64 overhead.
>
> In TrustAuth, we store as TEXT/Base64 for developer experience at current scale.

---

**Q18: What is `clientDataJSON.crossOrigin` and why does it matter?**

> `crossOrigin: true` means the WebAuthn operation was initiated from an iframe on a different
> origin than the top-level page. By default, WebAuthn operations in cross-origin iframes are
> blocked unless the parent page grants the `"publickey-credentials-create"` Permission Policy.
>
> Attackers have tried to embed WebAuthn flows in cross-origin iframes to hijack credentials.
> WebAuthn's origin binding and the `crossOrigin` flag prevent this.

---

**Q19: What's the difference between `UP` (User Present) and `UV` (User Verified) flags?**

> - **`UP` (User Present):** User physically interacted with the authenticator (e.g., touched the YubiKey button). Proves the device is in use.
> - **`UV` (User Verified):** User completed a verification step (fingerprint, face recognition, PIN). Proves the right user is present.
>
> `userVerification: "required"` mandates `UV=1`. Without this, someone could authenticate by just
> touching a hardware key without PIN verification — proving device possession but not user identity.

---

**Q20: How would you implement FIDO2 credential binding to prevent account takeover during registration?**

> The registration endpoint is protected by an authenticated session. In our implementation,
> `register/options` requires the user to already exist in the DB (not auto-created in production).
> A malicious actor can't register a credential for another user because:
>
> 1. The challenge is stored against the actual `userId` of the authenticated user
> 2. The `verify` endpoint reads userId from the challenge, not from the request body
> 3. So even if an attacker crafts a registration request claiming to be user X, the challenge
>    they generate (step 1 with their session) is stored against their own userId
>
> In a future version: add step-up authentication before allowing credential registration — require
> the user to complete TOTP or email OTP before adding a new FIDO2 device.

---

## 11. Topics to Study on YouTube

| Topic | Why You Need It |
|-------|----------------|
| WebAuthn / FIDO2 explained | Background + concepts |
| Public key cryptography (RSA, ECDSA) | Understanding signature verification |
| CBOR (Concise Binary Object Representation) | Data format used internally |
| JWT vs WebAuthn | Common interview comparison |
| Multi-factor authentication deep dive | Context for FIDO2's role |
| Redis GETDEL atomic operations | Understanding challenge store design |
| Credential phishing attacks and mitigations | Security context |
| Browser WebAuthn API (navigator.credentials) | Client-side understanding |
