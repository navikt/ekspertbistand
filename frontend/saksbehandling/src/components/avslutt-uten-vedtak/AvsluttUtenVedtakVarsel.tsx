import { LocalAlert } from "@navikt/ds-react";
import type { AvsluttUtenVedtakArsak } from "../../hooks/useSak";
import { AVSLUTT_UTEN_VEDTAK_TEKSTER } from "./avsluttUtenVedtak";

export default function AvsluttUtenVedtakVarsel({ arsak }: { arsak: AvsluttUtenVedtakArsak }) {
  const tekster = AVSLUTT_UTEN_VEDTAK_TEKSTER[arsak];
  return (
    <LocalAlert status={tekster.varselStatus}>
      <LocalAlert.Header>
        <LocalAlert.Title>{tekster.varselTittel}</LocalAlert.Title>
      </LocalAlert.Header>
      <LocalAlert.Content>{tekster.varselInnhold}</LocalAlert.Content>
    </LocalAlert>
  );
}
