const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_1";
const BOB_UID = "bob_owner_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write any store collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("products").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("products")
      .doc("prod_1")
      .set({
        userId: ALICE_UID,
        name: "Kopi Susu",
        sellPrice: 18000,
        stock: 10,
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Cross-user isolation: Bob cannot read or write Alice's POS data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(ALICE_UID)
      .collection("products")
      .doc("prod_1")
      .set({
        userId: ALICE_UID,
        name: "Kopi Susu",
        sellPrice: 18000,
        stock: 25,
        createdAt: new Date(Date.now() - 5000),
        updatedAt: new Date(Date.now() - 5000),
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("products").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("products")
      .doc("prod_1")
      .update({
        sellPrice: 1000,
        updatedAt: new Date(Date.now() - 1000),
      })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("cashboxes")
      .doc("box_1")
      .set({
        userId: ALICE_UID,
        name: "Kas Laci",
        boxType: "TUNAI",
        balance: 500000,
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner can create, list, and partially update StoreProfile, Category, Product, and Cashbox", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // StoreProfile create & partial update
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("store_profile")
      .doc("main")
      .set({
        userId: ALICE_UID,
        storeName: "Toko Berkah",
        queuePrefix: "A",
        nextQueueNumber: 1,
        queueEnabled: true,
        posMode: "RESTO_ANTRIAN",
        themeMode: "SYSTEM",
        printerPaperMm: 58,
        createdAt: past,
        updatedAt: past,
      })
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("store_profile")
      .doc("main")
      .update({
        nextQueueNumber: 2,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Product create, list, update
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("products")
      .doc("prod_1")
      .set({
        userId: ALICE_UID,
        name: "Es Kopi Gula Aren",
        sku: "KOPI-01",
        barcode: "8991234567890",
        buyPrice: 9000,
        sellPrice: 18000,
        stock: 50,
        minStock: 5,
        unit: "Cup",
        active: true,
        createdAt: past,
        updatedAt: past,
      })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").get()
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("products")
      .doc("prod_1")
      .update({
        stock: 48,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject ghost/id field on product create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("products")
      .doc("prod_ghost")
      .set({
        id: "prod_ghost",
        userId: ALICE_UID,
        name: "Ghost",
        sellPrice: 5000,
        stock: 1,
        createdAt: past,
        updatedAt: past,
      })
  );
});

test("ProductTransaction, FinancialTransaction, CashFlow, and DebtRecord validation & immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Valid ProductTransaction create
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("product_transactions")
      .doc("tx_1")
      .set({
        userId: ALICE_UID,
        invoiceNumber: "INV-20261214-001",
        txType: "PENJUALAN",
        queueNumber: "A-001",
        contactName: "Umum",
        operatorName: "Admin",
        cashboxId: "box_tunai",
        cashboxName: "Kas Utama",
        paymentMethod: "TUNAI",
        subtotal: 36000,
        discountAmount: 0,
        taxAmount: 0,
        totalAmount: 36000,
        paidAmount: 50000,
        changeAmount: 14000,
        items: [
          {
            productId: "prod_1",
            productName: "Es Kopi Gula Aren",
            unitPrice: 18000,
            costPrice: 9000,
            quantity: 2,
            subtotal: 36000,
          },
        ],
        epochMillis: Date.now() - 1000,
        createdAt: past,
        updatedAt: past,
      })
  );

  // ProductTransaction is immutable (update denied)
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("product_transactions")
      .doc("tx_1")
      .update({
        totalAmount: 0,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // DebtRecord create and partial payment update
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("debts")
      .doc("debt_1")
      .set({
        userId: ALICE_UID,
        kind: "PIUTANG",
        contactName: "Budi Santoso",
        contactPhone: "08123456789",
        totalAmount: 100000,
        paidAmount: 0,
        status: "BELUM_LUNAS",
        dueDateText: "2026-12-20",
        epochMillis: Date.now() - 1000,
        createdAt: past,
        updatedAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("debts")
      .doc("debt_1")
      .update({
        paidAmount: 50000,
        status: "CICILAN",
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Overpaying beyond totalAmount fails
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("debts")
      .doc("debt_1")
      .update({
        paidAmount: 150000,
        status: "LUNAS",
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Future timestamp fails
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("financial_transactions")
      .doc("fin_future")
      .set({
        userId: ALICE_UID,
        txType: "PENGELUARAN_UMUM",
        title: "Listrik",
        amount: 250000,
        cashboxId: "box_tunai",
        epochMillis: Date.now(),
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );
});

test("Role-based hidden menus on StoreProfile and Device collection CRUD & isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Create StoreProfile with roleHiddenMenus
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("store_profile")
      .doc("main")
      .set({
        userId: ALICE_UID,
        storeName: "KasirKu Bistro",
        posMode: "RESTO_ANTRIAN",
        roleHiddenMenus: {
          OWNER: [],
          KASIR: ["PEMBELIAN", "PENGATURAN"],
          GUDANG: ["PENJUALAN"],
        },
        createdAt: past,
        updatedAt: past,
      })
  );

  // Reject invalid role key in roleHiddenMenus
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("store_profile")
      .doc("main")
      .update({
        roleHiddenMenus: {
          UNKNOWN_ROLE: ["PEMBELIAN"],
        },
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Device create, read, update by owner
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("device")
      .doc("dev_pixel_01")
      .set({
        userId: ALICE_UID,
        deviceName: "Google Pixel 8",
        deviceType: "Handphone",
        manufacturer: "Google",
        model: "Pixel 8",
        osName: "Android",
        osVersion: "Android 14 (API 34)",
        sdkInt: 34,
        appVersion: "1.0",
        lastSeenEpochMillis: Date.now() - 1000,
        createdAt: past,
        updatedAt: past,
      })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("device").get()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("device")
      .doc("dev_pixel_01")
      .update({
        osVersion: "Android 15 (API 35)",
        sdkInt: 35,
        lastSeenEpochMillis: Date.now() - 500,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Cross-user isolation on device collection
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("device").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("device")
      .doc("dev_bob_01")
      .set({
        userId: ALICE_UID,
        deviceName: "Rogue",
        deviceType: "Handphone",
        osName: "Android",
        osVersion: "Android 14",
        lastSeenEpochMillis: Date.now() - 500,
        createdAt: past,
        updatedAt: past,
      })
  );

  // Reject ghost id field in device doc
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("device")
      .doc("dev_ghost")
      .set({
        id: "dev_ghost",
        userId: ALICE_UID,
        deviceName: "Ghost Phone",
        deviceType: "Handphone",
        osName: "Android",
        osVersion: "Android 14",
        lastSeenEpochMillis: Date.now() - 500,
        createdAt: past,
        updatedAt: past,
      })
  );
});

