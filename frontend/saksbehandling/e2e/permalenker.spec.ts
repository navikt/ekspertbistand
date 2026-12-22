import { expect, test, type Page } from "@playwright/test";
import { openMockedPage } from "./mock";

const sakId = "9c2f7a10-0000-4000-8000-000000002030";
const sakssti = `/oversikt/${sakId}`;
const sakslenke = `${sakssti}?fane=refusjon`;
const sakslenkeMedFragment = `${sakslenke}&visning=a%2Bb#refusjon`;
const sesjonssti = "/oauth2/session";
const saksoppslag = (id: string) => `/api/saksbehandling/v1/saker/${id}`;

async function svarMedStatus(page: Page, sti: string, status: number) {
  // Overstyr ett svar før forespørselen når appens MSW-mocker.
  await page.addInitScript(
    ({ sti, status }) => {
      const fetch = window.fetch;
      window.fetch = (input, init) => {
        const url = new URL(input instanceof Request ? input.url : input, window.location.origin);
        if (url.origin === window.location.origin && url.pathname === sti) {
          return Promise.resolve(Response.json({}, { status }));
        }
        return fetch(input, init);
      };
    },
    { sti, status }
  );
}

async function mockInnloggingsside(page: Page) {
  await page.route(
    (url) => url.pathname === "/oauth2/login",
    (route) => route.fulfill({ contentType: "text/html", body: "<title>Innlogging</title>" })
  );
}

async function forventReturmaal(page: Page, returmål: string) {
  await expect(page).toHaveURL((url) => url.pathname === "/oauth2/login");
  expect(new URL(page.url()).searchParams.getAll("redirect")).toEqual([returmål]);
}

test("åpner riktig sak og fane direkte og etter oppdatering", async ({ page }) => {
  const sak = page.getByRole("heading", { level: 1, name: "Testperson" });
  const fane = page.getByRole("tab", { name: "Refusjon", exact: true, selected: true });

  await openMockedPage(page, sakslenke);
  await expect(page).toHaveURL(sakslenke);
  await expect(sak).toBeVisible();
  await expect(fane).toBeVisible();

  await page.reload();
  await expect(page).toHaveURL(sakslenke);
  await expect(sak).toBeVisible();
  await expect(fane).toBeVisible();
});

test("sender hele sakslenken til innlogging når økten mangler", async ({ page }) => {
  await mockInnloggingsside(page);
  await svarMedStatus(page, sesjonssti, 401);
  await page.goto(sakslenkeMedFragment);
  await forventReturmaal(page, sakslenkeMedFragment);
});

test("beholder sakslenken når brukeren prøver innlogging på nytt", async ({ page }) => {
  await mockInnloggingsside(page);
  await svarMedStatus(page, sesjonssti, 500);
  await page.goto(sakslenke);
  await page.getByRole("link", { name: "Prøv innlogging" }).click();
  await forventReturmaal(page, sakslenke);
});

test("beholder sakslenken når API-et krever ny innlogging", async ({ page }) => {
  await mockInnloggingsside(page);
  await svarMedStatus(page, saksoppslag(sakId), 401);
  await page.goto(sakslenke);
  await forventReturmaal(page, sakslenke);
});

test("bruker ikke et eksternt returmål fra URL-en", async ({ page }) => {
  const adresse = `${sakslenke}&redirect=https%3A%2F%2Fexample.com`;
  await mockInnloggingsside(page);
  await svarMedStatus(page, sesjonssti, 401);
  await page.goto(adresse);
  await forventReturmaal(page, adresse);
});

for (const { id, status, melding } of [
  {
    id: "ugyldig",
    status: 400,
    melding: "Lenken har en ugyldig saks-ID. Sjekk at du har kopiert hele lenken.",
  },
  { id: sakId, status: 403, melding: "Du har ikke tilgang til denne saken." },
  { id: "9c2f7a10-0000-4000-8000-000000009999", status: 404, melding: "Fant ikke saken." },
]) {
  test(`viser egen feilmelding på sakslenken ved ${status}`, async ({ page }) => {
    const sti = `/oversikt/${id}`;
    await svarMedStatus(page, saksoppslag(id), status);
    await openMockedPage(page, sti);
    await expect(page.getByText(melding, { exact: true })).toBeVisible();
    await expect(page).toHaveURL(sti);
    await expect(page.getByRole("heading", { level: 1, name: "Testperson" })).toHaveCount(0);
  });
}
