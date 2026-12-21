import { useRef, useState } from "react";
import { ArrowRedoIcon } from "@navikt/aksel-icons";
import {
  BodyShort,
  Button,
  HStack,
  InfoCard,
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
  useRefusjonsforhandsvarsel,
  useRefusjonsforhandsvarselForhandsvisning,
  useRefusjonsforhandsvarselHandling,
  useRefusjonsvurderingForhandsvisning,
} from "../../hooks/useRefusjon";
import type { SakDetaljer } from "../../hooks/useSak";
import { formatKroner } from "../../utils/belop";
import { PdfForhandsvisning } from "../pdf";
import RefusjonVurderingKort from "./RefusjonVurderingKort";
import RefusjonVurderingsbrev from "./RefusjonVurderingsbrev";

export type RedusertRefusjonSkjema = {
  belop: string;
  begrunnelse: string;
  avslagsbegrunnelse?: string;
};
export type RefusjonVurderingsvalg = Refusjonsutfall | "FORHANDSVARSEL";

type Props = {
  sak: SakDetaljer;
  refusjon: RefusjonStatusDto;
  valg: RefusjonVurderingsvalg | null;
  setValg: (valg: RefusjonVurderingsvalg | null) => void;
  skjema: RedusertRefusjonSkjema;
  setSkjema: (skjema: RedusertRefusjonSkjema) => void;
  kreverNyForhandsvisning: boolean;
  onGrunnlagEndret: () => void;
  visAvvistSending: (melding: string | null) => void;
  onForrige: () => void;
  onSendt: (utfall: Refusjonsutfall) => void;
};

const formatTidspunkt = (iso: string) =>
  new Intl.DateTimeFormat("nb-NO", { dateStyle: "long", timeStyle: "short" }).format(new Date(iso));

const formatSvarfrist = (dato: string) =>
  new Intl.DateTimeFormat("nb-NO", { dateStyle: "long", timeZone: "Europe/Oslo" }).format(
    new Date(dato)
  );

export default function RefusjonVurderingSteg({
  sak,
  refusjon,
  valg,
  setValg,
  skjema,
  setSkjema,
  kreverNyForhandsvisning,
  onGrunnlagEndret,
  visAvvistSending,
  onForrige,
  onSendt,
}: Props) {
  const [utfallsfeil, setUtfallsfeil] = useState(false);
  const [feltfeil, setFeltfeil] = useState<{
    belop?: string;
    begrunnelse?: string;
    avslagsbegrunnelse?: string;
  }>({});
  const [forhandsvist, setForhandsvist] = useState<ForelopigRefusjonsvurderingInput | null>(null);
  const [forhandsvarselForhandsvist, setForhandsvarselForhandsvist] = useState(false);
  const belopRef = useRef<HTMLInputElement>(null);
  const begrunnelseRef = useRef<HTMLTextAreaElement>(null);
  const avslagsbegrunnelseRef = useRef<HTMLTextAreaElement>(null);
  const { sendTilBeslutter, hentStatusPåNytt, isSaving, error, erMottatt } =
    useForelopigRefusjonsvurdering(sak.sakId, visAvvistSending);
  const forhandsvarsel = useRefusjonsforhandsvarsel(sak.sakId, refusjon.refusjonskravId, true);
  const forhandsvarselHandling = useRefusjonsforhandsvarselHandling(
    sak.sakId,
    refusjon.refusjonskravId
  );
  const forhandsvarselBrev = useRefusjonsforhandsvarselForhandsvisning(
    sak.sakId,
    refusjon.refusjonskravId
  );
  const vurderingsbrev = useRefusjonsvurderingForhandsvisning(sak.sakId, refusjon.refusjonskravId);
  const varsel = forhandsvarsel.forhandsvarsel;
  const redusert = valg === "GODKJENN_REDUSERT";
  const avslatt = valg === "AVSLAA";
  const senderForhandsvarsel = valg === "FORHANDSVARSEL";
  const laast =
    isSaving ||
    erMottatt ||
    vurderingsbrev.isLoading ||
    forhandsvarsel.isLoading ||
    !!forhandsvarsel.error ||
    forhandsvarselHandling.isSaving ||
    forhandsvarselBrev.isLoading;
  const bestillingVenter = varsel?.status === "BESTILT" || forhandsvarselHandling.erMottatt;
  const belop = /^\d+$/.test(skjema.belop.trim()) ? Number(skjema.belop.trim()) : NaN;
  const avslagsbegrunnelse = skjema.avslagsbegrunnelse ?? "";
  const hindringFullGodkjenning =
    refusjon.innvilgetBelopKroner === null
      ? "Innvilget tilskudd mangler. Refusjonskravet kan ikke godkjennes før tilskuddsbeløpet er tilgjengelig."
      : refusjon.belopKroner > refusjon.innvilgetBelopKroner
        ? "Beløpet i refusjonskravet er høyere enn innvilget tilskudd. Velg «Godkjenn med redusert beløp»."
        : null;
  const ugyldigFullGodkjenning = valg === "GODKJENN" && hindringFullGodkjenning !== null;
  const harSendtForhandsvarsel = varsel?.status === "SENDT" && !!varsel.id;
  const referanser = {
    forhandsvarselId: harSendtForhandsvarsel ? varsel.id : null,
    arbeidsgiverSvarId: harSendtForhandsvarsel ? (varsel.svar?.id ?? null) : null,
  };
  const kanAvslaa = harSendtForhandsvarsel;

  const redigerVurdering = () => {
    setForhandsvist(null);
    vurderingsbrev.nullstill();
  };
  const redigerForhandsvarsel = () => {
    setForhandsvarselForhandsvist(false);
    forhandsvarselBrev.nullstill();
  };

  const forhandsvisForhandsvarsel = async () => {
    const begrunnelse = skjema.begrunnelse.trim();
    const feil = !begrunnelse
      ? "Skriv en begrunnelse til arbeidsgiver."
      : begrunnelse.length > MAKS_BEGRUNNELSE_REFUSJON
        ? `Begrunnelsen kan ha maks ${MAKS_BEGRUNNELSE_REFUSJON} tegn.`
        : undefined;
    setFeltfeil({ ...feltfeil, begrunnelse: feil });
    if (feil) {
      begrunnelseRef.current?.focus();
      return;
    }
    if (await forhandsvarselBrev.forhandsvis(begrunnelse)) setForhandsvarselForhandsvist(true);
  };

  const sendForhandsvarsel = async () => {
    if (!forhandsvarselForhandsvist || !forhandsvarselBrev.fil) return;
    if (await forhandsvarselHandling.bestill(skjema.begrunnelse.trim())) {
      setForhandsvarselForhandsvist(false);
      setValg(null);
    }
  };

  const hentForhandsvarselStatus = async () => {
    if (await forhandsvarselHandling.hentStatusPåNytt()) {
      setForhandsvarselForhandsvist(false);
      setValg(null);
    }
  };

  const forhandsvisVurdering = async () => {
    if (valg === "GODKJENN" && kreverNyForhandsvisning) {
      const input: ForelopigRefusjonsvurderingInput = { utfall: "GODKJENN", ...referanser };
      if (await vurderingsbrev.forhandsvis(input)) setForhandsvist(input);
      return;
    }

    if (redusert) {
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
        ...referanser,
      };
      if (await vurderingsbrev.forhandsvis(input)) setForhandsvist(input);
      return;
    }

    if (!avslatt || !kanAvslaa) return;
    const begrunnelse = avslagsbegrunnelse.trim();
    const feil = !begrunnelse
      ? "Skriv en begrunnelse for avslaget."
      : begrunnelse.length > MAKS_BEGRUNNELSE_REFUSJON
        ? `Begrunnelsen kan ha maks ${MAKS_BEGRUNNELSE_REFUSJON} tegn.`
        : undefined;
    setFeltfeil({ ...feltfeil, avslagsbegrunnelse: feil });
    if (feil) {
      avslagsbegrunnelseRef.current?.focus();
      return;
    }
    const input: ForelopigRefusjonsvurderingInput = {
      utfall: "AVSLAA",
      begrunnelseArbeidsgiver: begrunnelse,
      ...referanser,
    };
    if (await vurderingsbrev.forhandsvis(input)) setForhandsvist(input);
  };

  const oppdaterGrunnlag = async () => {
    onGrunnlagEndret();
    redigerVurdering();
    await forhandsvarsel.hentStatusPåNytt();
  };

  const sjekkVurderingsstatus = async () => {
    const utfall = await hentStatusPåNytt(refusjon.refusjonskravId, oppdaterGrunnlag);
    if (utfall !== null) onSendt(utfall);
  };

  const sendVurdering = async () => {
    if (valg === "GODKJENN") {
      if (ugyldigFullGodkjenning) return;
      if (kreverNyForhandsvisning && (!forhandsvist || !vurderingsbrev.fil)) return;
      const input = kreverNyForhandsvisning
        ? forhandsvist
        : ({ utfall: "GODKJENN", ...referanser } as const);
      if (!input) return;
      const sendt = await sendTilBeslutter(refusjon, input, oppdaterGrunnlag);
      if (sendt) {
        onSendt(input.utfall);
      }
      return;
    }
    if (
      !valg ||
      valg === "FORHANDSVARSEL" ||
      (avslatt && !kanAvslaa) ||
      ((redusert || avslatt) && (!forhandsvist || !vurderingsbrev.fil))
    ) {
      return;
    }
    const input = forhandsvist;
    if (!input) return;
    const sendt = await sendTilBeslutter(refusjon, input, oppdaterGrunnlag);
    if (sendt) {
      onSendt(input.utfall);
    }
  };

  const statusFeil = forhandsvarsel.error;
  const visFeil =
    error || vurderingsbrev.error || forhandsvarselHandling.error || forhandsvarselBrev.error;

  return (
    <VStack gap="space-24" align="start">
      {visFeil && (
        <LocalAlert status="error" role="alert">
          <LocalAlert.Header>
            <LocalAlert.Title>
              {error
                ? erMottatt
                  ? "Kunne ikke hente status for vurderingen"
                  : "Kunne ikke sende til beslutter"
                : forhandsvarselHandling.error
                  ? "Kunne ikke sende forhåndsvarselet"
                  : vurderingsbrev.error || forhandsvarselBrev.error
                    ? "Kunne ikke forhåndsvise brevet"
                    : "Kunne ikke hente forhåndsvarselet"}
            </LocalAlert.Title>
          </LocalAlert.Header>
          <LocalAlert.Content>
            {error ??
              forhandsvarselHandling.error ??
              vurderingsbrev.error ??
              forhandsvarselBrev.error}
          </LocalAlert.Content>
        </LocalAlert>
      )}
      {statusFeil && (
        <LocalAlert status="error" role="alert">
          <LocalAlert.Header>
            <LocalAlert.Title>Kunne ikke hente status for forhåndsvarselet</LocalAlert.Title>
          </LocalAlert.Header>
          <LocalAlert.Content>Last siden på nytt og prøv igjen.</LocalAlert.Content>
        </LocalAlert>
      )}
      {erMottatt && (
        <VStack gap="space-8" align="start">
          <BodyShort role="status">
            Vurderingen er mottatt. Venter på at lagringen bekreftes.
          </BodyShort>
          <Button
            type="button"
            variant="secondary"
            loading={isSaving}
            onClick={() => void sjekkVurderingsstatus()}
          >
            Hent status på nytt
          </Button>
        </VStack>
      )}
      {harSendtForhandsvarsel && varsel?.sendtTidspunkt && varsel.svarfrist && (
        <InfoCard data-color="info" size="small">
          <InfoCard.Header icon={<ArrowRedoIcon aria-hidden />}>
            <InfoCard.Title as="h3">Forhåndsvarsel sendt</InfoCard.Title>
          </InfoCard.Header>
          <InfoCard.Content>
            <VStack gap="space-4">
              <BodyShort role="status">
                Sendt {formatTidspunkt(varsel.sendtTidspunkt)}. Svarfristen er{" "}
                {formatSvarfrist(varsel.svarfrist)}. Arbeidsgiver kan også svare etter fristen så
                lenge svarmuligheten er åpen. Den stenges når du sender vurderingen til beslutter,
                også før fristen. Den åpnes ikke igjen.
              </BodyShort>
            </VStack>
          </InfoCard.Content>
        </InfoCard>
      )}
      {bestillingVenter && (
        <InfoCard data-color="info" size="small">
          <InfoCard.Header icon={<ArrowRedoIcon aria-hidden />}>
            <InfoCard.Title as="h3">Venter på at forhåndsvarselet blir lagret</InfoCard.Title>
          </InfoCard.Header>
          <InfoCard.Content>
            <BodyShort role="status">
              Bestillingen er mottatt. Brevet er ikke bekreftet tilgjengelig ennå.
            </BodyShort>
            <Button
              type="button"
              variant="secondary"
              loading={forhandsvarselHandling.isSaving}
              onClick={() => void hentForhandsvarselStatus()}
            >
              Hent status på nytt
            </Button>
          </InfoCard.Content>
        </InfoCard>
      )}
      {!forhandsvist && !forhandsvarselForhandsvist && !bestillingVenter && (
        <RadioGroup
          legend="Vurdering"
          value={valg ?? ""}
          onChange={(verdi: RefusjonVurderingsvalg) => {
            setValg(verdi);
            setUtfallsfeil(false);
            setFeltfeil({});
            redigerVurdering();
            redigerForhandsvarsel();
          }}
          error={utfallsfeil ? "Velg vurdering." : undefined}
          disabled={laast || !!statusFeil}
        >
          <Radio value="GODKJENN">Godkjenn refusjonskrav</Radio>
          <Radio value="GODKJENN_REDUSERT">Godkjenn med redusert beløp</Radio>
          {!harSendtForhandsvarsel && (
            <Radio
              value="FORHANDSVARSEL"
              disabled={varsel?.status === "BESTILT" || forhandsvarsel.isLoading}
            >
              Send forhåndsvarsel
            </Radio>
          )}
          {kanAvslaa && <Radio value="AVSLAA">Avslå refusjonskrav</Radio>}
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
      {senderForhandsvarsel && !bestillingVenter && (
        <>
          <InfoCard data-color="info" size="small">
            <InfoCard.Header icon={<ArrowRedoIcon aria-hidden />}>
              <InfoCard.Title as="h3">Arbeidsgiver får tre uker til å svare</InfoCard.Title>
            </InfoCard.Header>
            <InfoCard.Content>
              <BodyShort>
                Fristen regnes fra brevet blir tilgjengelig for arbeidsgiver. Svarmuligheten stenges
                når du sender vurderingen til beslutter, også før fristen. Den åpnes ikke igjen.
              </BodyShort>
            </InfoCard.Content>
          </InfoCard>
          <Textarea
            ref={begrunnelseRef}
            label="Begrunnelse for forhåndsvarselet"
            description="Teksten blir synlig i brevet til arbeidsgiver."
            value={skjema.begrunnelse}
            readOnly={forhandsvarselForhandsvist}
            disabled={laast}
            maxLength={MAKS_BEGRUNNELSE_REFUSJON}
            error={feltfeil.begrunnelse}
            onChange={(e) => {
              redigerForhandsvarsel();
              setSkjema({ ...skjema, begrunnelse: e.target.value });
              setFeltfeil({ ...feltfeil, begrunnelse: undefined });
            }}
          />
          {forhandsvarselForhandsvist && forhandsvarselBrev.fil && (
            <PdfForhandsvisning bredde={360} fil={forhandsvarselBrev.fil} />
          )}
          <HStack gap="space-16">
            <Button
              type="button"
              variant="secondary"
              onClick={forhandsvarselForhandsvist ? redigerForhandsvarsel : onForrige}
              disabled={laast}
            >
              Forrige
            </Button>
            {forhandsvarselForhandsvist ? (
              <Button
                type="button"
                loading={forhandsvarselHandling.isSaving}
                disabled={laast || !forhandsvarselBrev.fil}
                onClick={() => void sendForhandsvarsel()}
              >
                Send forhåndsvarsel
              </Button>
            ) : (
              <Button
                type="button"
                loading={forhandsvarselBrev.isLoading}
                disabled={laast}
                onClick={() => void forhandsvisForhandsvarsel()}
              >
                Forhåndsvis forhåndsvarselet
              </Button>
            )}
          </HStack>
        </>
      )}
      {redusert && !bestillingVenter && (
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
              redigerVurdering();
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
              redigerVurdering();
              setSkjema({ ...skjema, begrunnelse: e.target.value });
              setFeltfeil({ ...feltfeil, begrunnelse: undefined });
            }}
          />
          {forhandsvist && vurderingsbrev.fil && (
            <PdfForhandsvisning bredde={360} fil={vurderingsbrev.fil} />
          )}
        </>
      )}
      {avslatt && !bestillingVenter && (
        <>
          <BodyShort>
            Du foreslår å avslå refusjonskravet. Det blir ikke utbetalt noe beløp hvis beslutter
            godkjenner avslaget.
          </BodyShort>
          <Textarea
            ref={avslagsbegrunnelseRef}
            label="Begrunnelse for avslaget"
            description="Teksten blir synlig i avslagsbrevet til arbeidsgiver."
            value={avslagsbegrunnelse}
            readOnly={!!forhandsvist}
            disabled={laast}
            maxLength={MAKS_BEGRUNNELSE_REFUSJON}
            error={feltfeil.avslagsbegrunnelse}
            onChange={(e) => {
              redigerVurdering();
              setSkjema({ ...skjema, avslagsbegrunnelse: e.target.value });
              setFeltfeil({ ...feltfeil, avslagsbegrunnelse: undefined });
            }}
          />
          {forhandsvist && vurderingsbrev.fil && (
            <PdfForhandsvisning bredde={360} fil={vurderingsbrev.fil} />
          )}
        </>
      )}
      {valg && valg !== "FORHANDSVARSEL" && !ugyldigFullGodkjenning && !bestillingVenter && (
        <RefusjonVurderingKort
          sak={sak}
          refusjon={refusjon}
          tittelNivå="h3"
          forslag={{
            utfall: valg,
            godkjentBelopKroner: avslatt
              ? null
              : redusert
                ? Number.isSafeInteger(belop) && belop > 0
                  ? belop
                  : null
                : refusjon.belopKroner,
            begrunnelseArbeidsgiver: avslatt ? avslagsbegrunnelse : undefined,
          }}
        />
      )}
      {valg === "GODKJENN" && !ugyldigFullGodkjenning && !bestillingVenter && (
        <RefusjonVurderingsbrev
          sakId={sak.sakId}
          refusjonskravId={refusjon.refusjonskravId}
          versjon={null}
          fattet={false}
        />
      )}
      {valg === "GODKJENN" && kreverNyForhandsvisning && forhandsvist && vurderingsbrev.fil && (
        <PdfForhandsvisning bredde={360} fil={vurderingsbrev.fil} />
      )}
      {!erMottatt && !bestillingVenter && valg !== "FORHANDSVARSEL" && (
        <HStack gap="space-16">
          <Button
            type="button"
            variant="secondary"
            onClick={forhandsvist ? redigerVurdering : onForrige}
            disabled={laast}
          >
            Forrige
          </Button>
          {(redusert || avslatt || (valg === "GODKJENN" && kreverNyForhandsvisning)) &&
          !forhandsvist ? (
            <Button
              type="button"
              loading={vurderingsbrev.isLoading}
              disabled={laast || (avslatt && !kanAvslaa)}
              onClick={() => void forhandsvisVurdering()}
            >
              {kreverNyForhandsvisning
                ? "Forhåndsvis vurderingen på nytt"
                : "Forhåndsvis foreløpig vurdering"}
            </Button>
          ) : (
            <Button
              type="button"
              loading={isSaving}
              disabled={
                laast ||
                !valg ||
                ugyldigFullGodkjenning ||
                ((redusert || avslatt || (valg === "GODKJENN" && kreverNyForhandsvisning)) &&
                  !vurderingsbrev.fil)
              }
              onClick={() => void sendVurdering()}
            >
              Send til beslutter
            </Button>
          )}
        </HStack>
      )}
    </VStack>
  );
}
