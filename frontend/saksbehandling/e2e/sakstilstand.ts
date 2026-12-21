import { mutate } from "swr";
import type { SakDetaljer } from "../src/hooks/useSak";
import type { RefusjonStatusDto } from "../src/hooks/useRefusjon";
import {
  refusjonsvurderingSendingUrl,
  SAKSBEHANDLING_SAK_URL,
  SAKSBEHANDLING_REFUSJON_URL,
  SAKSBEHANDLING_REFUSJON_FORHANDSVISNING_URL,
  SAKSBEHANDLING_REFUSJON_FORELOPIG_VURDERING_URL,
} from "../src/utils/constants";
import { mockInnloggetAnsatt, type InnloggetAnsatt } from "../src/mock/ansatt";
import { worker } from "../src/mocks/browser";
import { http, HttpResponse } from "msw";

/**
 * Kjøres i nettleseren via `import("/e2e/sakstilstand.ts")`. Vite gir samme SWR-instans som appen,
 * så endringen vises som om saken ble oppdatert av en annen mens siden var åpen.
 */
export async function endreSak(sakId: string, endring: Partial<SakDetaljer>) {
  await mutate<SakDetaljer>(
    SAKSBEHANDLING_SAK_URL(sakId),
    (sak) => (sak ? { ...sak, ...endring } : sak),
    { revalidate: false }
  );
}

export async function endreRefusjon(sakId: string, endring: Partial<RefusjonStatusDto>) {
  await mutate<RefusjonStatusDto>(
    SAKSBEHANDLING_REFUSJON_URL(sakId),
    (refusjon) => (refusjon ? { ...refusjon, ...endring } : refusjon),
    { revalidate: false }
  );
}

export async function byttMockAnsatt(sakId: string, ansatt: Pick<InnloggetAnsatt, "id" | "navn">) {
  Object.assign(mockInnloggetAnsatt, ansatt);
  await Promise.all([
    mutate("/api/saksbehandling/v1/meg"),
    mutate(SAKSBEHANDLING_SAK_URL(sakId)),
    mutate(SAKSBEHANDLING_REFUSJON_URL(sakId)),
  ]);
}

export function settRefusjonsbrevFeil(sakId: string, feil: boolean) {
  worker.resetHandlers();
  if (feil) {
    worker.use(
      http.post(
        SAKSBEHANDLING_REFUSJON_FORHANDSVISNING_URL(sakId, ":kravId"),
        () => new HttpResponse(null, { status: 503 })
      )
    );
  }
}

export function avvisNesteVurderingssendingEtterStatusfeil(sakId: string) {
  const url = SAKSBEHANDLING_REFUSJON_FORELOPIG_VURDERING_URL(sakId, ":kravId");
  const sendingId = "999";
  const statusUrl = refusjonsvurderingSendingUrl(url, sendingId);
  worker.use(
    http.post(url, () => HttpResponse.json({ sendingId }, { status: 202 }), { once: true }),
    http.get(statusUrl, () => new HttpResponse(null, { status: 503 }), { once: true }),
    http.get(statusUrl, () => HttpResponse.json({ status: "AVVIST" }))
  );
}
