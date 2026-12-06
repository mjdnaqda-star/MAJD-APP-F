const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const MANAGER_A_UID = "manager_a_uid";
const MANAGER_B_UID = "manager_b_uid";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

test("Unauthenticated user cannot read or write tenants", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("tenants").get());
  await assertFails(
    unauthDb.collection("tenants").doc("tenant_a").set({
      code: "T-01",
      name: "مؤسسة أ",
      ownerName: "أحمد",
      managerUid: MANAGER_A_UID,
      memberUids: [MANAGER_A_UID],
      defaultCurrency: "YER",
      status: "ACTIVE",
      createdBy: MANAGER_A_UID,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Manager A full tenant/well/beneficiary/voucher/payment/expense isolation", async () => {
  const dbA = testEnv.authenticatedContext(MANAGER_A_UID).firestore();
  const dbB = testEnv.authenticatedContext(MANAGER_B_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    dbA.collection("tenants").doc("tenant_a").set({
      code: "T-A",
      name: "مؤسسة النور للمياه",
      ownerName: "مدير أ",
      managerUid: MANAGER_A_UID,
      memberUids: [MANAGER_A_UID],
      defaultCurrency: "YER",
      status: "ACTIVE",
      createdBy: MANAGER_A_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    dbA.collection("tenants").doc("tenant_a").collection("wells").doc("well_a1").set({
      tenantId: "tenant_a",
      managerUid: MANAGER_A_UID,
      memberUids: [MANAGER_A_UID],
      code: "W-A1",
      name: "بئر الرحمة",
      operatingSystemType: "SOLAR",
      calculationMethod: "TIME",
      status: "ACTIVE",
      createdBy: MANAGER_A_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    dbA.collection("tenants").doc("tenant_a").collection("beneficiaries").doc("ben_a1").set({
      tenantId: "tenant_a",
      managerUid: MANAGER_A_UID,
      memberUids: [MANAGER_A_UID],
      code: "B-1",
      fullName: "مزرعة الوادي",
      phone: "770001122",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    dbA.collection("tenants").doc("tenant_a").collection("vouchers").doc("v_a1").set({
      tenantId: "tenant_a",
      managerUid: MANAGER_A_UID,
      memberUids: [MANAGER_A_UID],
      voucherNumber: "DEL-20261206-0001",
      wellId: "well_a1",
      beneficiaryId: "ben_a1",
      status: "PARTIAL",
      currency: "YER",
      total: 5000,
      paidAmount: 2000,
      remainingAmount: 3000,
      createdBy: MANAGER_A_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    dbA.collection("tenants").doc("tenant_a").collection("payments").doc("p_a1").set({
      tenantId: "tenant_a",
      managerUid: MANAGER_A_UID,
      memberUids: [MANAGER_A_UID],
      voucherId: "v_a1",
      amount: 2000,
      currency: "YER",
      createdBy: MANAGER_A_UID,
      createdAt: ts,
    })
  );

  await assertSucceeds(
    dbA.collection("tenants").doc("tenant_a").collection("expenses").doc("e_a1").set({
      tenantId: "tenant_a",
      managerUid: MANAGER_A_UID,
      memberUids: [MANAGER_A_UID],
      expenseType: "MAINTENANCE",
      amount: 1500,
      currency: "YER",
      description: "صيانة مضخة",
      createdBy: MANAGER_A_UID,
      createdAt: ts,
    })
  );

  await assertSucceeds(
    dbB.collection("tenants").doc("tenant_b").set({
      code: "T-B",
      name: "مؤسسة الكوثر",
      ownerName: "مدير ب",
      managerUid: MANAGER_B_UID,
      memberUids: [MANAGER_B_UID],
      defaultCurrency: "SAR",
      status: "ACTIVE",
      createdBy: MANAGER_B_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cross-tenant reads & writes denied
  await assertFails(dbB.collection("tenants").doc("tenant_a").collection("vouchers").doc("v_a1").get());
  await assertFails(
    dbB.collection("tenants").doc("tenant_a").collection("payments").doc("p_hack").set({
      tenantId: "tenant_a",
      managerUid: MANAGER_B_UID,
      memberUids: [MANAGER_B_UID],
      voucherId: "v_a1",
      amount: 100,
      currency: "YER",
      createdBy: MANAGER_B_UID,
      createdAt: ts,
    })
  );
  // Delete always denied on financial/voucher records
  await assertFails(dbA.collection("tenants").doc("tenant_a").collection("vouchers").doc("v_a1").delete());
  await assertFails(dbA.collection("tenants").doc("tenant_a").collection("payments").doc("p_a1").delete());
});
