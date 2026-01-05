const {onDocumentUpdated, onDocumentCreated} = require("firebase-functions/v2/firestore");
const {onSchedule} = require("firebase-functions/v2/scheduler");
const {onCall} = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const {google} = require("googleapis");

// Initialize Firebase Admin
if (!admin.apps.length) {
  admin.initializeApp();
}
const db = admin.firestore();

// Google Play Developer API setup
const auth = new google.auth.GoogleAuth({
  keyFile: "./amori-fd0c1-6765e436896b.json", // update if needed
  scopes: ["https://www.googleapis.com/auth/androidpublisher"],
});
const androidPublisher = google.androidpublisher({
  version: "v3",
  auth,
});

// **NOTIFICATION FUNCTION (converted to v2)**
exports.notifyGroupOnWidgetUpdate = onDocumentUpdated(
    "groups/{groupId}",
    async (event) => {
      const groupId = event.params.groupId;
      const beforeData = event.data.before.data();
      const afterData = event.data.after.data();

      console.log(`Processing update for group ${groupId}`);

      // --- Determine what changed ---
      const updates = [];

      // Image widget change detection - FIXED
      const imageChanged =
        beforeData.widgetImageUrl !== afterData.widgetImageUrl ||
        beforeData.widgetImageMessage !== afterData.widgetImageMessage ||
        hasTimestampChanged(beforeData.lastUpdated, afterData.lastUpdated);

      if (imageChanged && (afterData.widgetImageUrl ||
       afterData.widgetImageMessage)) {
        updates.push("image");
        console.log(`Image change detected for group ${groupId}`);
      }

      // Note widget change detection - FIXED
      const noteChanged =
        beforeData.widgetNote !== afterData.widgetNote ||
        beforeData.widgetNoteName !== afterData.widgetNoteName ||
        hasTimestampChanged(beforeData.noteLastUpdated,
            afterData.noteLastUpdated);

      if (noteChanged && (afterData.widgetNote || afterData.widgetNoteName)) {
        updates.push("note");
        console.log(`Note change detected for group ${groupId}`);
      }

      // List widget change detection - FIXED
      const listChanged =
        beforeData.widgetListTitle !== afterData.widgetListTitle ||
        JSON.stringify(beforeData.widgetListItems || []) !==
        JSON.stringify(afterData.widgetListItems || []) ||
        hasTimestampChanged(beforeData.listLastUpdated,
            afterData.listLastUpdated);

      if (listChanged && (afterData.widgetListTitle ||
       (afterData.widgetListItems && afterData.widgetListItems.length > 0))) {
        updates.push("list");
        console.log(`List change detected for group ${groupId}`);
      }

      // Mood widget change detection - FIXED
      const moodChanged =
        JSON.stringify(beforeData.moods || {}) !==
        JSON.stringify(afterData.moods || {});

      if (moodChanged && afterData.moods &&
      Object.keys(afterData.moods).length > 0) {
        updates.push("mood");
        console.log(`Mood change detected for group ${groupId}`);
      }

      if (updates.length === 0) {
        console.log(`No relevant widget changes detected for
         group ${groupId}. Skipping push.`);
        return;
      }

      console.log(`Detected changes for group ${groupId}:
      ${updates.join(", ")}`);

      // --- Collect member tokens ---
      const members = afterData.members || [];
      if (members.length === 0) {
        console.log(`No members in group ${groupId}`);
        return;
      }

      console.log(`Members list for group ${groupId}:`, members);

      const tokens = [];

      // ✅ Use Promise.all for parallel lookups - IMPROVED ERROR HANDLING
      const tokenPromises = members.map(async (username) => {
        try {
          const userSnap = await db.collectionGroup("public")
              .where("username", "==", username)
              .get();

          if (userSnap.empty) {
            console.log(`No user found with username: ${username}`);
            return;
          }

          for (const doc of userSnap.docs) {
            const publicRef = doc.ref.parent; // /users/{uid}/public
            const userDocRef = publicRef.parent; // /users/{uid}
            const userUid = userDocRef.id;

            console.log(`Found user ${username} with UID: ${userUid}`);

            try {
              // Try both "info" and "tokens" documents to be safe
              const infoDoc = await db.collection("users")
                  .doc(userUid)
                  .collection("private")
                  .doc("info")
                  .get();

              const tokenDoc = await db.collection("users")
                  .doc(userUid)
                  .collection("private")
                  .doc("tokens")
                  .get();

              let tokenList = [];

              // Check info document first
              if (infoDoc.exists) {
                const infoTokens = infoDoc.get("fcmTokens") ||
                 infoDoc.get("fcmToken");
                if (infoTokens) {
                  tokenList = Array.isArray(infoTokens) ? infoTokens :
                  [infoTokens];
                  console.log(`Found tokens in info doc for ${username}`);
                }
              }

              // Also check tokens document if no tokens found in info
              if (tokenList.length === 0 && tokenDoc.exists) {
                const docTokens = tokenDoc.get("fcmTokens") ||
                 tokenDoc.get("fcmToken");
                if (docTokens) {
                  tokenList = Array.isArray(docTokens) ? docTokens :
                   [docTokens];
                  console.log(`Found tokens in tokens doc for ${username}`);
                }
              }

              // Filter valid tokens
              const validTokens = tokenList.filter((token) =>
                token && typeof token === "string" && token.trim() !== "",
              ).map((token) => token.trim());

              if (validTokens.length > 0) {
                tokens.push(...validTokens);
                console.log(`Added ${validTokens.length} valid tokens for
                 ${username}`);
              } else {
                console.log(`No valid tokens found for ${username}`);
              }
            } catch (tokenError) {
              console.error(`Error getting tokens for ${username}:`,
                  tokenError);
            }
          }
        } catch (error) {
          console.error(`Error finding user ${username}:`, error);
        }
      });

      // Wait for all token collection promises
      await Promise.all(tokenPromises);

      console.log(`Total tokens collected for group ${groupId}:
       ${tokens.length}`);

      if (tokens.length === 0) {
        console.log(`No FCM tokens found for members in
         group ${groupId}`);
        return;
      }

      // --- Send notifications for each update type - IMPROVED ---
      const notificationPromises = updates.map(async (updateType) => {
        const message = {
          tokens,
          data: {
            groupId,
            updateType,
            timestamp: Date.now().toString(), // Add timestamp
          },
          android: {
            priority: "high",
            ttl: 3600, // 1 hour TTL
          },
          apns: {
            headers: {
              "apns-priority": "10",
            },
          },
        };

        try {
          const response =
          await admin.messaging().sendEachForMulticast(message);
          console.log(`FCM sent for ${updateType} in group ${groupId}:`,
              {
                successCount: response.successCount,
                failureCount: response.failureCount,
              });

          // Log any failed tokens for debugging
          if (response.failureCount > 0) {
            response.responses.forEach((resp, idx) => {
              if (!resp.success) {
                const errorMessage = resp.error &&
                resp.error.message ? resp.error.message : "Unknown error";
                console.error(`Failed to send to token ${idx}:
                 ${errorMessage}`);
              }
            });
          }
        } catch (error) {
          console.error(`Error sending FCM for
          ${updateType} in group ${groupId}:`, error);
        }
      });

      // Wait for all notifications to be sent
      await Promise.all(notificationPromises);
      console.log(`Completed processing notifications for
       group ${groupId}`);
    });

// Helper function to compare timestamps properly
function hasTimestampChanged(before, after) {
  if (!before && !after) return false;
  if (!before || !after) return true;

  try {
    const beforeMillis = before.toMillis ? before.toMillis() : before;
    const afterMillis = after.toMillis ? after.toMillis() : after;
    return beforeMillis !== afterMillis;
  } catch (error) {
    console.error("Error comparing timestamps:", error);
    return true; // Assume changed if we can't compare
  }
}

// **PURCHASE VERIFICATION FUNCTIONS**

/**
 * verifyGooglePlayPurchase
 *
 * Triggered when a document is created in purchase_verifications.
 * Verifies the purchase with Google Play, updates the verification doc,
 * and updates the user_subscriptions document.
 */
exports.verifyGooglePlayPurchase = onDocumentCreated(
    "purchase_verifications/{purchaseId}",
    async (event) => {
      const snap = event.data;
      const data = snap.data();
      const {productId, purchaseToken, userId, productType} = data || {};

      console.log("🚀 verifyGooglePlayPurchase TRIGGERED for doc:", event.params.purchaseId, {
        productId,
        userId,
        productType,
        purchaseToken: purchaseToken ? purchaseToken.substring(0, 20) + "..." : null,
      });

      // Basic validation
      if (!productId || !purchaseToken || !userId || !productType) {
        console.error("❌ Missing required purchase fields on incoming doc:", data);
        await snap.ref.update({
          verificationStatus: "failed",
          errorMessage: "Missing required purchase data",
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
          timestamp: data.timestamp || admin.firestore.FieldValue.serverTimestamp(),
        });
        return;
      }

      try {
        const packageName = "com.ben.amori";
        const isSubscription = productType === "subs" || productType === "subscription";

        console.log(`🔍 Verifying ${isSubscription ? "subscription" : "in-app"} purchase for user ${userId}`);

        // Call correct Play API
        let response;
        if (isSubscription) {
          response = await androidPublisher.purchases.subscriptions.get({
            packageName,
            subscriptionId: productId,
            token: purchaseToken,
          });
        } else {
          response = await androidPublisher.purchases.products.get({
            packageName,
            productId,
            token: purchaseToken,
          });
        }

        const verificationResult = response && response.data ? response.data : {};
        console.log("📊 Google Play response (trimmed):", {
          purchaseState: verificationResult.purchaseState,
          acknowledged: verificationResult.acknowledged,
          expiryTimeMillis: verificationResult.expiryTimeMillis,
          autoRenewing: verificationResult.autoRenewing,
        });

        // Normalize fields
        const purchaseState = parseInt(
        verificationResult.purchaseState !== undefined ? verificationResult.purchaseState : 0,
        10,
        );

        // Some APIs use `acknowledged` boolean; normalize to boolean
        const acknowledged = verificationResult.acknowledged === true || verificationResult.acknowledgementState === 1;

        const now = Date.now();
        const expiryTime = verificationResult.expiryTimeMillis ?
        parseInt(verificationResult.expiryTimeMillis, 10) :
        null;

        // Consider it active only if purchased and (for subs) not expired
        const isActive = purchaseState === 0 && (isSubscription ? (expiryTime && expiryTime > now) : true);

        console.log("✅ Determined purchase status:", {purchaseState, acknowledged, expiryTime, isActive});

        // If not active, mark verification failed and set user_subscriptions inactive
        if (!isActive) {
          const reason = purchaseState === 1 ? "Subscription was canceled by Google Play" :
                         purchaseState === 2 ? "Subscription is pending" :
                         "Subscription has expired";
          console.warn("❌ Purchase is not active:", reason);

          await snap.ref.update({
            verificationStatus: "failed",
            errorMessage: reason,
            purchaseState,
            acknowledged,
            isActive: false,
            updatedAt: admin.firestore.FieldValue.serverTimestamp(),
            timestamp: (data && data.timestamp) || admin.firestore.FieldValue.serverTimestamp(),
          });

          // Update user_subscriptions to reflect inactive
          await updateUserSubscription(userId, {
            productId,
            purchaseState,
            isActive: false,
            expiryTimeMillis: expiryTime,
            autoRenewing: verificationResult.autoRenewing || false,
            acknowledged,
          });

          return;
        }

        // Update verification doc as verified
        await snap.ref.update({
          verificationStatus: "verified",
          purchaseState,
          acknowledged,
          expiryTimeMillis: verificationResult.expiryTimeMillis || null,
          isAutoRenewing: verificationResult.autoRenewing || false,
          isActive,
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
          timestamp: (data && data.timestamp) || admin.firestore.FieldValue.serverTimestamp(),
        });

        // Update user subscription doc
        await updateUserSubscription(userId, {
          productId,
          purchaseState,
          isActive,
          expiryTimeMillis: verificationResult.expiryTimeMillis || null,
          autoRenewing: verificationResult.autoRenewing || false,
          acknowledged,
        });

        // Optionally acknowledge via Play Developer API if needed (server-side)
        if (!acknowledged && isActive) {
          console.log("🔄 Acknowledging purchase on Play Developer API...");
          try {
            await acknowledgePurchaseDirectly(productId, purchaseToken, productType, userId);
          } catch (ackErr) {
            console.error("❌ Acknowledgment failed:", ackErr);
          // don't fail the whole function; user_subscriptions already updated above
          }
        }

        console.log(`✅ Purchase verified and user_subscriptions updated for user ${userId}`);
      } catch (error) {
        console.error("❌ verifyGooglePlayPurchase caught error:", error);
        await snap.ref.update({
          verificationStatus: "failed",
          errorMessage: (error && error.message) || String(error),
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
          timestamp: admin.firestore.FieldValue.serverTimestamp(),
        });
      }
    });

/**
 * Directly acknowledges a Google Play purchase.
 *
 * @param {string} productId - The ID of the purchased product.
 * @param {string} purchaseToken - The purchase token from Google Play.
 * @param {string} productType - The type of product ("subs" or "inapp").
 * @param {string} userId - The Firestore user ID.
 * @return {Promise<void>}
 */
async function acknowledgePurchaseDirectly(productId, purchaseToken, productType, userId) {
  try {
    const packageName = "com.ben.amori";
    const isSubscription = productType === "subs" || productType === "subscription";

    console.log(`acknowledgePurchaseDirectly: ${productId} (subscription=${isSubscription})`);

    if (isSubscription) {
      await androidPublisher.purchases.subscriptions.acknowledge({
        packageName,
        subscriptionId: productId,
        token: purchaseToken,
        requestBody: {},
      });
    } else {
      await androidPublisher.purchases.products.acknowledge({
        packageName,
        productId,
        token: purchaseToken,
        requestBody: {},
      });
    }

    console.log("Successfully acknowledged purchase on Play:", productId);

    // ✅ FIXED: Update user_subscriptions with proper acknowledgment
    const userRef = db.collection("user_subscriptions").doc(userId);
    await userRef.update({
      acknowledged: true, // ✅ Use only this field
      isSubscribed: true, // Since we just acknowledged it
      lastSubscriptionCheck: admin.firestore.FieldValue.serverTimestamp(),
      updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    });

    // ✅ ALSO: Update the purchase_verifications document
    const purchaseQuery = db.collection("purchase_verifications")
        .where("userId", "==", userId)
        .where("purchaseToken", "==", purchaseToken)
        .limit(1);

    const purchaseSnapshot = await purchaseQuery.get();
    if (!purchaseSnapshot.empty) {
      const purchaseDoc = purchaseSnapshot.docs[0];
      await purchaseDoc.ref.update({
        acknowledged: true,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });
    }

    console.log("✅ Updated user_subscriptions and purchase_verifications with acknowledgment");
  } catch (error) {
    console.error("Failed to acknowledge purchase directly:", error);
    // don't rethrow; acknowledgement failure is non-fatal (we still updated user_subscriptions earlier)
  }
}

/**
 * Updates the user's subscription document in Firestore.
 *
 * @param {string} userId - The Firestore user ID.
 * @param {Object} purchaseData - Data about the purchase.
 * @param {string} purchaseData.productId - The product ID.
 * @param {number} purchaseData.purchaseState - Purchase state (0 = purchased, 1 = canceled).
 * @param {boolean} purchaseData.isActive - Whether the purchase is currently active.
 * @param {?number} purchaseData.expiryTimeMillis - Expiry timestamp (if subscription).
 * @param {boolean} purchaseData.autoRenewing - Whether the subscription auto-renews.
 * @param {boolean} purchaseData.acknowledged - Whether the purchase was acknowledged.
 * @return {Promise<void>}
 */
async function updateUserSubscription(userId, purchaseData) {
  const userRef = db.collection("user_subscriptions").doc(userId);

  // ✅ FIXED: Use acknowledged consistently (not both acknowledged and isAcknowledged)
  const acknowledged = !!purchaseData.acknowledged;
  const isActive = !!purchaseData.isActive;

  // Determine isSubscribed: must be active AND acknowledged
  const isSubscribed = isActive && acknowledged;

  const subscriptionData = {
    isActive: isActive,
    subscriptionId: purchaseData.productId || null,
    expiryTime: purchaseData.expiryTimeMillis || null,
    productType: "subscription",
    purchaseState: typeof purchaseData.purchaseState !== "undefined" ? purchaseData.purchaseState : null,
    autoRenewing: !!purchaseData.autoRenewing,
    acknowledged: acknowledged, // ✅ Use only this field
    updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    isSubscribed: isSubscribed,
    lastSubscriptionCheck: admin.firestore.FieldValue.serverTimestamp(),
  };

  await userRef.set(subscriptionData, {merge: true});

  console.log(`📝 updateUserSubscription: user=${userId} active=${isActive} acknowledged=${acknowledged} isSubscribed=${isSubscribed}`);
}


/**
 * Function to link user accounts and refresh subscription status.
 *
 * This callable function looks for the latest verified purchase for the authenticated user
 * and copies that state into user_subscriptions/{uid} (useful if the client didn't send purchase to the server).
 */
exports.linkUserAccount = onCall(async (request) => {
  const userId = request.auth && request.auth.uid;
  if (!userId) {
    throw new Error("User must be authenticated");
  }

  console.log("🔗 linkUserAccount called for user:", userId);

  try {
    const q = db
        .collection("purchase_verifications")
        .where("userId", "==", userId)
        .where("verificationStatus", "==", "verified")
        .where("isActive", "==", true)
        .orderBy("timestamp", "desc")
        .limit(1);

    const snapshot = await q.get();

    if (snapshot.empty) {
      console.log("❌ No active verified purchases found for user:", userId);
      return {success: false, message: "No active verified purchases found for this user"};
    }

    const latest = snapshot.docs[0].data();
    console.log("✅ Found active purchase for linking:", latest.productId);

    await updateUserSubscription(userId, {
      productId: latest.productId,
      purchaseState: latest.purchaseState,
      isActive: latest.isActive,
      expiryTimeMillis: latest.expiryTimeMillis,
      autoRenewing: latest.isAutoRenewing,
      acknowledged: latest.acknowledged,
    });

    return {success: true, message: "Account linked successfully"};
  } catch (error) {
    console.error("❌ linkUserAccount error:", error);
    throw new Error("Failed to link account: " + error.message);
  }
});

/**
 * Scheduled function to re-verify active purchases.
 *
 * Runs once per day and revalidates `purchase_verifications` that are marked verified & isActive==true.
 * If Google Play indicates it's expired/cancelled, we update both purchase_verifications and user_subscriptions.
 */
exports.reverifyActivePurchases = onSchedule("every 24 hours", async (event) => {
  console.log("🔄 Scheduled reverifyActivePurchases starting...");

  const now = Date.now();

  // Find verified purchases that are currently active (we'll re-check them)
  const q = db
      .collection("purchase_verifications")
      .where("verificationStatus", "==", "verified")
      .where("isActive", "==", true);

  try {
    const snapshot = await q.get();
    console.log("🔍 reverifyActivePurchases: found", snapshot.size, "verified active purchase documents");

    const promises = [];

    snapshot.forEach((doc) => {
      const data = doc.data();
      const purchaseToken = data.purchaseToken;
      const productId = data.productId;
      const productType = data.productType;
      const userId = data.userId;

      if (!purchaseToken || !productId || !userId) {
        console.warn("⚠️ Skipping reverify doc missing fields:", doc.id);
        return;
      }

      const isSubscription = productType === "subs" || productType === "subscription";

      const p = (async () => {
        try {
          let response;
          if (isSubscription) {
            response = await androidPublisher.purchases.subscriptions.get({
              packageName: "com.ben.amori",
              subscriptionId: productId,
              token: purchaseToken,
            });
          } else {
            response = await androidPublisher.purchases.products.get({
              packageName: "com.ben.amori",
              productId,
              token: purchaseToken,
            });
          }

          const vr = response.data || {};
          const purchaseState = parseInt(vr.purchaseState !== undefined ? vr.purchaseState : 0, 10);
          const acknowledged = vr.acknowledged === true || vr.acknowledgementState === 1;
          const expiryTime = vr.expiryTimeMillis ? parseInt(vr.expiryTimeMillis, 10) : null;
          const isActiveNow = purchaseState === 0 && (isSubscription ? (expiryTime && expiryTime > now) : true);

          if (!isActiveNow) {
            console.log("❌ reverifyActivePurchases: purchase no longer active for doc", doc.id, "user", userId);

            await doc.ref.update({
              verificationStatus: "failed",
              errorMessage: "Expired or cancelled on re-check",
              purchaseState,
              acknowledged,
              isActive: false,
              updatedAt: admin.firestore.FieldValue.serverTimestamp(),
            });

            // Update user_subscriptions accordingly
            await updateUserSubscription(userId, {
              productId,
              purchaseState,
              isActive: false,
              expiryTimeMillis: expiryTime,
              autoRenewing: vr.autoRenewing || false,
              acknowledged,
            });
          } else {
          // keep active, optionally refresh timestamps
            await doc.ref.update({
              lastReverifiedAt: admin.firestore.FieldValue.serverTimestamp(),
            });
          }
        } catch (err) {
          console.error("❌ Error re-verifying doc", doc.id, err);
        }
      })();

      promises.push(p);
    });

    await Promise.all(promises);
    console.log("✅ reverifyActivePurchases finished");
  } catch (err) {
    console.error("❌ reverifyActivePurchases failed:", err);
  }
});
