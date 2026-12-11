import { Heading, Textarea, VStack } from "@navikt/ds-react";
import type { AvsluttUtenVedtak } from "../../hooks/useSak";
import AvsluttUtenVedtakBrev from "./AvsluttUtenVedtakBrev";
import AvsluttUtenVedtakVarsel from "./AvsluttUtenVedtakVarsel";
import { AVSLUTT_UTEN_VEDTAK_TEKSTER, feltBeskrivelse, feltLabel } from "./avsluttUtenVedtak";

const formatDato = (iso: string) =>
  new Intl.DateTimeFormat("nb-NO", { day: "numeric", month: "short", year: "numeric" }).format(
    new Date(iso)
  );

export default function AvsluttUtenVedtakVisning({
  sakId,
  avsluttUtenVedtak,
}: {
  sakId: string;
  avsluttUtenVedtak: AvsluttUtenVedtak;
}) {
  const { arsak, tekstDeltaker, tekstArbeidsgiver, avsluttetAvNavn, tidspunkt } = avsluttUtenVedtak;

  return (
    <VStack gap="space-24">
      <Heading level="2" size="small">
        {AVSLUTT_UTEN_VEDTAK_TEKSTER[arsak].visningstittel(avsluttetAvNavn, formatDato(tidspunkt))}
      </Heading>
      <AvsluttUtenVedtakVarsel arsak={arsak} />
      <Textarea
        label={feltLabel(arsak, "deltaker")}
        description={feltBeskrivelse("deltaker")}
        value={tekstDeltaker}
        readOnly
        minRows={2}
      />
      <Textarea
        label={feltLabel(arsak, "arbeidsgiver")}
        description={feltBeskrivelse("arbeidsgiver")}
        value={tekstArbeidsgiver}
        readOnly
        minRows={2}
      />
      <AvsluttUtenVedtakBrev modus="lagret" sakId={sakId} />
    </VStack>
  );
}
