import { useRef, useState } from "react";
import {
  BodyShort,
  Button,
  HStack,
  LocalAlert,
  Radio,
  RadioGroup,
  Textarea,
  TextField,
  VStack,
} from "@navikt/ds-react";
import {
  type ForelopigRefusjonsvurderingInput,
  type RefusjonStatusDto,
  type Refusjonsutfall,
  MAKS_BEGRUNNELSE_REFUSJON,
  useForelopigRefusjonsvurdering,
  useRefusjonsvurderingForhandsvisning,
} from "../../hooks/useRefusjon";
import type { SakDetaljer } from "../../hooks/useSak";
import { formatKroner } from "../../utils/belop";
import { PdfForhandsvisning } from "../pdf";
import RefusjonVurderingKort from "./RefusjonVurderingKort";
import RefusjonVurderingsbrev from "./RefusjonVurderingsbrev";

export type RedusertRefusjonSkjema = { belop: string; begrunnelse: string };

type Props = {
  sak: SakDetaljer;
  refusjon: RefusjonStatusDto;
  utfall: Refusjonsutfall | null;
  setUtfall: (utfall: Refusjonsutfall) => void;
  skjema: RedusertRefusjonSkjema;
  setSkjema: (skjema: RedusertRefusjonSkjema) => void;
  onForrige: () => void;
  onSendt: (utfall: Refusjonsutfall) => void;
};

export default function RefusjonVurderingSteg({
  sak,
  refusjon,
  utfall,
  setUtfall,
  skjema,
  setSkjema,
  onForrige,
  onSendt,
}: Props) {
  const [utfallsfeil, setUtfallsfeil] = useState(false);
  const [feltfeil, setFeltfeil] = useState<{ belop?: string; begrunnelse?: string }>({});
  const [forhandsvist, setForhandsvist] = useState<ForelopigRefusjonsvurderingInput | null>(null);
  const belopRef = useRef<HTMLInputElement>(null);
  const begrunnelseRef = useRef<HTMLTextAreaElement>(null);
  const { sendTilBeslutter, isSaving, error, erMottatt } = useForelopigRefusjonsvurdering(
    sak.sakId
  );
  const brev = useRefusjonsvurderingForhandsvisning(sak.sakId, refusjon.refusjonskravId);
  const redusert = utfall === "GODKJENN_REDUSERT";
  const laast = isSaving || erMottatt || brev.isLoading;
  const belop = /^\d+$/.test(skjema.belop.trim()) ? Number(skjema.belop.trim()) : NaN;
  const hindringFullGodkjenning =
    refusjon.innvilgetBelopKroner === null
      ? "Innvilget tilskudd mangler. Refusjonskravet kan ikke godkjennes før tilskuddsbeløpet er tilgjengelig."
      : refusjon.belopKroner > refusjon.innvilgetBelopKroner
        ? "Beløpet i refusjonskravet er høyere enn innvilget tilskudd. Velg «Godkjenn med redusert beløp»."
        : null;
  const ugyldigFullGodkjenning = utfall === "GODKJENN" && hindringFullGodkjenning !== null;

  const rediger = () => {
    setForhandsvist(null);
    brev.nullstill();
  };
  const forhandsvis = async () => {
    const feil: typeof feltfeil = {};
    if (!Number.isSafeInteger(belop) || belop <= 0) {
      feil.belop = "Skriv et beløp større enn 0 i hele kroner.";
    } else if (belop >= refusjon.belopKroner) {
      feil.belop = "Beløpet må være lavere enn beløpet i refusjonskravet.";
    } else if (refusjon.innvilgetBelopKroner === null || belop > refusjon.innvilgetBelopKroner) {
      feil.belop = "Beløpet kan ikke være høyere enn innvilget tilskudd.";
    }
    const begrunnelse = skjema.begrunnelse.trim();
    if (!begrunnelse) feil.begrunnelse = "Skriv en begrunnelse til arbeidsgiver.";
    else if (begrunnelse.length > MAKS_BEGRUNNELSE_REFUSJON) {
      feil.begrunnelse = `Begrunnelsen kan ha maks ${MAKS_BEGRUNNELSE_REFUSJON} tegn.`;
    }
    setFeltfeil(feil);
    if (feil.belop || feil.begrunnelse) {
      (feil.belop ? belopRef : begrunnelseRef).current?.focus();
      return;
    }
    const input: ForelopigRefusjonsvurderingInput = {
      utfall: "GODKJENN_REDUSERT",
      godkjentBelopKroner: belop,
      begrunnelseArbeidsgiver: begrunnelse,
    };
    if (await brev.forhandsvis(input)) setForhandsvist(input);
  };
  const send = async () => {
    if (!utfall) {
      setUtfallsfeil(true);
      return;
    }
    const input = redusert ? forhandsvist : { utfall: "GODKJENN" as const };
    if (!input || (redusert && !brev.fil)) return;
    if (await sendTilBeslutter(refusjon, input)) {
      onSendt(input.utfall);
    }
  };

  return (
    <VStack gap="space-24" align="start">
      {(error || brev.error) && (
        <LocalAlert status="error" role="alert">
          <LocalAlert.Header>
            <LocalAlert.Title>
              {error ? "Kunne ikke sende til beslutter" : "Kunne ikke forhåndsvise brevet"}
            </LocalAlert.Title>
          </LocalAlert.Header>
          <LocalAlert.Content>{error ?? brev.error}</LocalAlert.Content>
        </LocalAlert>
      )}
      {erMottatt && (
        <BodyShort role="status">
          Vurderingen er mottatt. Venter på at lagringen bekreftes.
        </BodyShort>
      )}
      {!forhandsvist && (
        <RadioGroup
          legend="Vurdering"
          value={utfall ?? ""}
          onChange={(verdi: Refusjonsutfall) => {
            setUtfall(verdi);
            setUtfallsfeil(false);
            rediger();
          }}
          error={utfallsfeil ? "Velg vurdering." : undefined}
          disabled={laast}
        >
          <Radio value="GODKJENN">Godkjenn refusjonskrav</Radio>
          <Radio value="GODKJENN_REDUSERT">Godkjenn med redusert beløp</Radio>
          <Radio value="AVSLAA" disabled>
            Avslå refusjonskrav (kommer senere)
          </Radio>
        </RadioGroup>
      )}
      {ugyldigFullGodkjenning && (
        <LocalAlert status="warning" role="status">
          <LocalAlert.Header>
            <LocalAlert.Title as="h3">
              Refusjonskravet kan ikke godkjennes fullt ut
            </LocalAlert.Title>
          </LocalAlert.Header>
          <LocalAlert.Content>{hindringFullGodkjenning}</LocalAlert.Content>
        </LocalAlert>
      )}
      {utfall && !ugyldigFullGodkjenning && (
        <RefusjonVurderingKort
          sak={sak}
          refusjon={refusjon}
          tittelNivå="h3"
          forslag={{
            utfall,
            godkjentBelopKroner: redusert
              ? Number.isSafeInteger(belop) && belop > 0
                ? belop
                : null
              : refusjon.belopKroner,
          }}
        />
      )}
      {redusert && (
        <>
          <BodyShort>Beløp i refusjonskravet: {formatKroner(refusjon.belopKroner)}</BodyShort>
          <TextField
            ref={belopRef}
            label="Korrigert beløp"
            inputMode="numeric"
            value={skjema.belop}
            readOnly={!!forhandsvist}
            disabled={laast}
            error={feltfeil.belop}
            onChange={(e) => {
              rediger();
              setSkjema({ ...skjema, belop: e.target.value });
              setFeltfeil({ ...feltfeil, belop: undefined });
            }}
          />
          <Textarea
            ref={begrunnelseRef}
            label="Arbeidsgiver - tilpass begrunnelse"
            description="Teksten blir synlig i brevet til arbeidsgiver."
            value={skjema.begrunnelse}
            readOnly={!!forhandsvist}
            disabled={laast}
            maxLength={MAKS_BEGRUNNELSE_REFUSJON}
            error={feltfeil.begrunnelse}
            onChange={(e) => {
              rediger();
              setSkjema({ ...skjema, begrunnelse: e.target.value });
              setFeltfeil({ ...feltfeil, begrunnelse: undefined });
            }}
          />
          {forhandsvist && brev.fil && <PdfForhandsvisning bredde={360} fil={brev.fil} />}
        </>
      )}
      {utfall === "GODKJENN" && !ugyldigFullGodkjenning && (
        <RefusjonVurderingsbrev
          sakId={sak.sakId}
          refusjonskravId={refusjon.refusjonskravId}
          versjon={null}
          fattet={false}
        />
      )}
      <HStack gap="space-16">
        <Button
          type="button"
          variant="secondary"
          onClick={forhandsvist ? rediger : onForrige}
          disabled={laast}
        >
          Forrige
        </Button>
        {redusert && !forhandsvist ? (
          <Button type="button" loading={brev.isLoading} onClick={() => void forhandsvis()}>
            Forhåndsvis foreløpig vurdering
          </Button>
        ) : (
          <Button
            type="button"
            loading={isSaving}
            disabled={ugyldigFullGodkjenning || (redusert && !brev.fil)}
            onClick={() => void send()}
          >
            {erMottatt ? "Hent status på nytt" : "Send til beslutter"}
          </Button>
        )}
      </HStack>
    </VStack>
  );
}
