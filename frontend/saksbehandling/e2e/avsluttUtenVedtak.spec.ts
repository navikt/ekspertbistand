import { expect, test, type Page } from "@playwright/test";
import { openMockedPage } from "./mock";

const sakUrl = (nummer: string) => `/oversikt/9c2f7a10-0000-4000-8000-00000000${nummer}`;

async function velgIMeny(page: Page, valg: string) {
  await page.getByRole("main").getByRole("button", { name: "Meny" }).click();
  await page.getByRole("menuitem", { name: valg }).click();
}

const menyvalg = ["Avvis søknad", "Søknad trukket tilbake"];

for (const [beskrivelse, nummer] of [
  ["under behandling", "2002"],
  ["hos beslutter", "2003"],
]) {
  test(`saksbehandler på saken kan avslutte den uten vedtak når den er ${beskrivelse}`, async ({
    page,
  }) => {
    await openMockedPage(page, sakUrl(nummer));
    await page.getByRole("main").getByRole("button", { name: "Meny" }).click();

    for (const valg of menyvalg) {
      await expect(page.getByRole("menuitem", { name: valg })).toBeVisible();
    }
  });
}

test("menyen har ikke avslutt-valgene når saken tilhører en kollega", async ({ page }) => {
  await openMockedPage(page, sakUrl("2009"));
  await page.getByRole("main").getByRole("button", { name: "Meny" }).click();

  await expect(page.getByRole("menuitem", { name: "Overta som saksbehandler" })).toBeVisible();
  for (const valg of menyvalg) {
    await expect(page.getByRole("menuitem", { name: valg })).toHaveCount(0);
  }
});

test("registrerer søknaden som trukket tilbake", async ({ page }) => {
  await openMockedPage(page, sakUrl("2002"));
  await velgIMeny(page, "Søknad trukket tilbake");

  await expect(page.getByText("Søknaden er trukket tilbake", { exact: true })).toBeVisible();
  const deltaker = page.getByLabel("Deltaker - tilpass informasjonen");
  const arbeidsgiver = page.getByLabel("Arbeidsgiver - tilpass informasjonen");

  await page.getByRole("button", { name: "Forhåndsvis brev" }).click();
  await expect(page.getByText("Du må skrive en tekst til brevet.")).toHaveCount(2);

  await deltaker.fill("Arbeidsgiveren din har trukket søknaden.");
  await arbeidsgiver.fill("Dere har trukket søknaden.");
  await page.getByRole("button", { name: "Forhåndsvis brev" }).click();

  await expect(deltaker).toHaveAttribute("readonly");
  await expect(page.getByRole("link", { name: "Informasjonsbrev til deltaker.pdf" })).toBeVisible();
  await expect(
    page.getByRole("link", { name: "Informasjonsbrev til arbeidsgiver.pdf" })
  ).toBeVisible();

  await page.getByRole("button", { name: "Forrige" }).click();
  await expect(deltaker).not.toHaveAttribute("readonly");
  await page.getByRole("button", { name: "Forhåndsvis brev" }).click();
  await page.getByRole("button", { name: "Registrer søknaden som trukket tilbake" }).click();

  await expect(page.getByRole("heading", { name: "Søknaden er trukket tilbake" })).toBeVisible();
  await expect(page.getByText("Trekke søknad")).toBeVisible();
});

test("avviser søknaden når den er hos beslutter", async ({ page }) => {
  await openMockedPage(page, sakUrl("2003"));
  await velgIMeny(page, "Avvis søknad");

  await page.getByLabel("Deltaker - tilpass begrunnelse").fill("Søknaden skulle ikke vært sendt.");
  await page.getByLabel("Arbeidsgiver - tilpass begrunnelse").fill("Forutsetningene mangler.");
  await page.getByRole("button", { name: "Forhåndsvis brev" }).click();
  await page.getByRole("button", { name: "Avvis søknad" }).click();

  await expect(page.getByRole("heading", { name: "Søknad avvist" })).toBeVisible();
  await expect(page.getByText("Avvise søknad")).toBeVisible();
});

test("avbryt lukker skjemaet og viser vilkårsvurderingen igjen", async ({ page }) => {
  await openMockedPage(page, sakUrl("2002"));
  await velgIMeny(page, "Avvis søknad");
  await expect(page.getByText("Avvis søknaden", { exact: true })).toBeVisible();

  await page.getByRole("button", { name: "Avbryt" }).click();

  await expect(page.getByText("Avvis søknaden", { exact: true })).toHaveCount(0);
  await expect(page.getByRole("tab", { name: "Vilkårsvurdering" })).toBeVisible();
});

test("trukket sak viser registreringen i stedet for vilkårsvurdering og vedtak", async ({
  page,
}) => {
  await openMockedPage(page, sakUrl("2025"));

  await expect(
    page.getByRole("heading", { name: /^Søknaden er registrert som trukket tilbake av / })
  ).toBeVisible();
  await expect(page.getByLabel("Deltaker - tilpass informasjonen")).toHaveAttribute("readonly");
  await expect(page.getByRole("tab", { name: "Vilkårsvurdering" })).toHaveCount(0);
  await expect(page.getByRole("link", { name: "Informasjonsbrev til deltaker.pdf" })).toBeVisible();
});

test("avvist sak viser hvem som avviste den", async ({ page }) => {
  await openMockedPage(page, sakUrl("2026"));

  await expect(
    page.getByRole("heading", { name: /^Søknaden avvist av Hedda Hansen / })
  ).toBeVisible();
  await expect(page.getByLabel("Arbeidsgiver - tilpass begrunnelse")).toHaveAttribute("readonly");
});
