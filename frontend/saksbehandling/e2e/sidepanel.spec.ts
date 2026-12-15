import { expect, test, type Page } from "@playwright/test";
import { openMockedPage } from "./mock";

const sakUrl = "/oversikt/9c2f7a10-0000-4000-8000-000000002002";

const loggKnapp = (page: Page) => page.getByRole("button", { name: "Logg", exact: true });
const notatKnapp = (page: Page) => page.getByRole("button", { name: /^Notat, / });
const sidepanel = (page: Page) => page.locator("#sakssidepanel");
const skillelinje = (page: Page) => page.locator("#saksfaner + [role=separator]");

async function bredde(page: Page) {
  const boks = await sidepanel(page).boundingBox();
  expect(boks).not.toBeNull();
  return boks!.width;
}

test.use({ viewport: { width: 1440, height: 900 } });

test("sidepanelet for logg og notater kan dras bredere med tastaturet og beholder bredden", async ({
  page,
}) => {
  await openMockedPage(page, sakUrl);

  await loggKnapp(page).click();
  await expect(page.getByRole("region", { name: "Logg" })).toBeVisible();
  await expect(skillelinje(page)).toBeVisible();
  const standard = await bredde(page);

  await skillelinje(page).focus();
  for (let i = 0; i < 3; i++) await page.keyboard.press("ArrowLeft");
  await expect.poll(() => bredde(page)).toBeGreaterThan(standard + 20);
  const justert = await bredde(page);

  await notatKnapp(page).click();
  await expect(page.getByRole("region", { name: "Notater" })).toBeVisible();
  expect(await bredde(page)).toBeCloseTo(justert, 0);

  await notatKnapp(page).click();
  await expect(sidepanel(page)).toHaveCount(0);
  await expect(skillelinje(page)).toHaveCount(0);

  await loggKnapp(page).click();
  await expect.poll(() => bredde(page)).toBeCloseTo(justert, 0);
});
