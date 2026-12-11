import { Button, HStack, LocalAlert, Textarea, VStack } from "@navikt/ds-react";
import type { AvsluttUtenVedtakInput } from "../../hooks/useAvsluttUtenVedtak";
import AvsluttUtenVedtakBrev from "./AvsluttUtenVedtakBrev";
import AvsluttUtenVedtakVarsel from "./AvsluttUtenVedtakVarsel";
import { AVSLUTT_UTEN_VEDTAK_TEKSTER, feltBeskrivelse, feltLabel } from "./avsluttUtenVedtak";

/** Holdes i `SakPage`, så teksten ikke forsvinner når saksbehandler bytter fane. */
export type AvsluttUtenVedtakSkjemaTilstand = AvsluttUtenVedtakInput & {
  sakId: string;
  forhandsvisning: boolean;
  visFeil: boolean;
};

export const nyttAvsluttUtenVedtakSkjema = (
  sakId: string,
  arsak: AvsluttUtenVedtakInput["arsak"]
): AvsluttUtenVedtakSkjemaTilstand => ({
  sakId,
  arsak,
  tekstDeltaker: "",
  tekstArbeidsgiver: "",
  forhandsvisning: false,
  visFeil: false,
});

type Props = {
  tilstand: AvsluttUtenVedtakSkjemaTilstand;
  oppdater: (endring: Partial<AvsluttUtenVedtakSkjemaTilstand>) => void;
  onAvbryt: () => void;
  onSend: (input: AvsluttUtenVedtakInput) => void;
  isSaving: boolean;
  error: Error | null;
};

const MANGLER_TEKST = "Du må skrive en tekst til brevet.";

export default function AvsluttUtenVedtakSkjema({
  tilstand,
  oppdater,
  onAvbryt,
  onSend,
  isSaving,
  error,
}: Props) {
  const { sakId, arsak, tekstDeltaker, tekstArbeidsgiver, forhandsvisning, visFeil } = tilstand;
  const input: AvsluttUtenVedtakInput = {
    arsak,
    tekstDeltaker: tekstDeltaker.trim(),
    tekstArbeidsgiver: tekstArbeidsgiver.trim(),
  };
  const feilDeltaker = visFeil && !input.tekstDeltaker ? MANGLER_TEKST : undefined;
  const feilArbeidsgiver = visFeil && !input.tekstArbeidsgiver ? MANGLER_TEKST : undefined;

  const forhandsvis = () => {
    if (!input.tekstDeltaker || !input.tekstArbeidsgiver) {
      oppdater({ visFeil: true });
      return;
    }
    oppdater({ forhandsvisning: true, visFeil: false });
  };

  return (
    <VStack gap="space-24">
      <AvsluttUtenVedtakVarsel arsak={arsak} />
      <Textarea
        label={feltLabel(arsak, "deltaker")}
        description={feltBeskrivelse("deltaker")}
        value={tekstDeltaker}
        onChange={(e) => oppdater({ tekstDeltaker: e.target.value })}
        readOnly={forhandsvisning}
        error={feilDeltaker}
        minRows={4}
      />
      <Textarea
        label={feltLabel(arsak, "arbeidsgiver")}
        description={feltBeskrivelse("arbeidsgiver")}
        value={tekstArbeidsgiver}
        onChange={(e) => oppdater({ tekstArbeidsgiver: e.target.value })}
        readOnly={forhandsvisning}
        error={feilArbeidsgiver}
        minRows={4}
      />

      {forhandsvisning ? (
        <>
          <AvsluttUtenVedtakBrev modus="forhandsvisning" sakId={sakId} input={input} />
          {error && (
            <LocalAlert status="error" role="alert">
              <LocalAlert.Header>
                <LocalAlert.Title>Kunne ikke avslutte saken</LocalAlert.Title>
              </LocalAlert.Header>
              <LocalAlert.Content>{error.message}</LocalAlert.Content>
            </LocalAlert>
          )}
          <HStack gap="space-16">
            <Button
              type="button"
              variant="secondary"
              onClick={() => oppdater({ forhandsvisning: false })}
              disabled={isSaving}
            >
              Forrige
            </Button>
            <Button type="button" onClick={() => onSend(input)} loading={isSaving}>
              {AVSLUTT_UTEN_VEDTAK_TEKSTER[arsak].sendKnapp}
            </Button>
          </HStack>
        </>
      ) : (
        <HStack gap="space-16">
          <Button type="button" variant="secondary" onClick={onAvbryt}>
            Avbryt
          </Button>
          <Button type="button" onClick={forhandsvis}>
            Forhåndsvis brev
          </Button>
        </HStack>
      )}
    </VStack>
  );
}
