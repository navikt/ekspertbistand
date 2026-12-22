import { useState } from "react";
import { HourglassIcon } from "@navikt/aksel-icons";
import {
  BodyShort,
  Box,
  Button,
  Checkbox,
  CheckboxGroup,
  Detail,
  Heading,
  HStack,
  Label,
  LocalAlert,
  Select,
  Tag,
  VStack,
} from "@navikt/ds-react";
import {
  refusjonBeskjed,
  REFUSJON_ÅRSAKER,
  REFUSJON_ÅRSAKSREKKEFØLGE,
  type RefusjonStatusDto,
  type Refusjonsutfall,
  type RefusjonskravArsak,
  SLUTTRAPPORT_IKKE_BEKREFTET_TEKST,
  useRefusjonKontroll,
  useRefusjonVurdering,
} from "../hooks/useRefusjon";
import type { SakDetaljer } from "../hooks/useSak";
import { useSluttrapport } from "../hooks/useSluttrapport";
import ReturInfoKort from "./beslutning/ReturInfoKort";
import { RefusjonGodkjent, RefusjonTilBeslutning } from "./refusjon/RefusjonBeslutning";
import RefusjonVurderingSteg, {
  type RedusertRefusjonSkjema,
  type RefusjonVurderingsvalg,
} from "./refusjon/RefusjonVurderingSteg";

type Props = {
  sak: SakDetaljer;
  refusjon: RefusjonStatusDto;
  erTildeltSaksbehandler: boolean;
  erInnvilget: boolean;
  onSendt: (utfall: Refusjonsutfall) => void;
  visAvvistSending: (melding: string | null) => void;
};

export default function Refusjonskontroll({
  sak,
  refusjon,
  erTildeltSaksbehandler,
  erInnvilget,
  onSendt,
  visAvvistSending,
}: Props) {
  const sakId = sak.sakId;
  const erKontrollert = refusjon.status === "KONTROLLERT";
  // Et kontrollert krav har allerede fått «Ja» i steg 1.
  const [kontrollvalg, setKontrollvalg] = useState(erKontrollert ? "ja" : "");
  const [valgtSteg, setSteg] = useState<1 | 2 | null>(null);
  const [kreverNyForhandsvisning, setKreverNyForhandsvisning] = useState(false);
  const [utfall, setUtfall] = useState<RefusjonVurderingsvalg | null>(
    refusjon.sisteRetur ? (refusjon.forelopigVurdering?.utfall ?? null) : null
  );
  const [redusertSkjema, setRedusertSkjema] = useState<RedusertRefusjonSkjema>({
    belop:
      refusjon.forelopigVurdering?.utfall === "GODKJENN_REDUSERT"
        ? String(refusjon.forelopigVurdering.godkjentBelopKroner)
        : "",
    begrunnelse: refusjon.forelopigVurdering?.begrunnelseArbeidsgiver ?? "",
    avslagsbegrunnelse:
      refusjon.forelopigVurdering?.utfall === "AVSLAA"
        ? (refusjon.forelopigVurdering.begrunnelseArbeidsgiver ?? "")
        : "",
  });
  const [arsaker, setArsaker] = useState<RefusjonskravArsak[]>([]);
  const [arsaksfeil, setArsaksfeil] = useState(false);
  const { vurder, isSaving, error, erMottatt } = useRefusjonVurdering(sakId);
  const kontroll = useRefusjonKontroll(sakId);
  const kanVurdere =
    erTildeltSaksbehandler && erInnvilget && (refusjon.status === "MOTTATT" || erKontrollert);
  const sluttrapport = useSluttrapport(sakId, kanVurdere && erKontrollert && sak.harSluttrapport);
  const sluttrapportBekreftet = sluttrapport.sluttrapport?.status === "BEKREFTET";
  // Et kontrollert krav åpner på steg 2 når sluttrapporten er bekreftet.
  const steg = valgtSteg ?? (erKontrollert && sluttrapportBekreftet ? 2 : 1);
  const lagrer = isSaving || kontroll.isSaving;

  if (refusjon.status === "TIL_BESLUTNING") {
    return <RefusjonTilBeslutning sak={sak} refusjon={refusjon} />;
  }

  if (refusjon.status === "GODKJENT" || refusjon.status === "AVSLATT") {
    return <RefusjonGodkjent sak={sak} refusjon={refusjon} />;
  }

  if (refusjon.status === "NY_INNSENDING_KREVES") {
    const tidspunkt = refusjon.vurdertTidspunkt
      ? new Intl.DateTimeFormat("nb-NO", { dateStyle: "long", timeStyle: "short" }).format(
          new Date(refusjon.vurdertTidspunkt)
        )
      : "";
    return (
      <VStack gap="space-16" padding="space-16" paddingBlock="space-32">
        <HStack gap="space-8" justify="space-between" align="center">
          <Heading level="2" size="xsmall">
            Refusjonskrav avvist
          </Heading>
          <Tag
            size="small"
            variant="outline"
            data-color="info"
            icon={<HourglassIcon aria-hidden />}
          >
            Venter på nytt refusjonskrav
          </Tag>
        </HStack>
        <VStack gap="space-2">
          <Detail weight="semibold">Avvist av</Detail>
          <Detail>
            {refusjon.vurdertAvNavn} ({refusjon.vurdertAvIdent}) {tidspunkt}
          </Detail>
        </VStack>
        <Box borderWidth="0 0 1 0" borderColor="neutral-subtle" />
        <VStack gap="space-2">
          <Detail weight="semibold">Begrunnelse</Detail>
          {refusjon.arsaker.map((arsak) => (
            <Detail key={arsak}>{REFUSJON_ÅRSAKER[arsak].label}</Detail>
          ))}
        </VStack>
        <VStack gap="space-2">
          <Detail weight="semibold">Beskjed til arbeidsgiver</Detail>
          <Detail style={{ whiteSpace: "pre-line" }}>{refusjon.begrunnelse}</Detail>
        </VStack>
        <Detail>
          *Hvis arbeidsgiver ikke sender nytt refusjonskrav innen en uke, sender Nav en påminnelse.
        </Detail>
        <Box borderWidth="0 0 1 0" borderColor="neutral-subtle" />
      </VStack>
    );
  }

  const neste = () => {
    if (erKontrollert) {
      setSteg(2);
      return;
    }
    void kontroll.kontroller(refusjon);
  };
  const venterPåSluttrapport = erKontrollert && !sluttrapportBekreftet && !sluttrapport.isLoading;

  return (
    <VStack gap="space-24" align="start" padding="space-16" paddingBlock="space-32">
      {refusjon.sisteRetur && <ReturInfoKort retur={refusjon.sisteRetur} />}
      {!kanVurdere ? (
        <>
          <Heading level="2" size="xsmall">
            Kontroll av refusjonskrav
          </Heading>
          <BodyShort>
            {!erTildeltSaksbehandler
              ? "Det er bare tildelt saksbehandler som kan vurdere refusjonskravet."
              : "Saken må være innvilget før refusjonskravet kan vurderes."}
          </BodyShort>
        </>
      ) : steg === 2 ? (
        <RefusjonVurderingSteg
          sak={sak}
          refusjon={refusjon}
          valg={utfall}
          setValg={setUtfall}
          skjema={redusertSkjema}
          setSkjema={setRedusertSkjema}
          kreverNyForhandsvisning={kreverNyForhandsvisning}
          onGrunnlagEndret={() => setKreverNyForhandsvisning(true)}
          visAvvistSending={visAvvistSending}
          onSendt={onSendt}
          onForrige={() => setSteg(1)}
        />
      ) : (
        <>
          {error && (
            <LocalAlert status="error" role="alert">
              <LocalAlert.Header>
                <LocalAlert.Title>Kunne ikke bekrefte vurderingen</LocalAlert.Title>
              </LocalAlert.Header>
              <LocalAlert.Content>{error}</LocalAlert.Content>
            </LocalAlert>
          )}
          {kontroll.error && (
            <LocalAlert status="error" role="alert">
              <LocalAlert.Header>
                <LocalAlert.Title>Kunne ikke lagre kontrollen</LocalAlert.Title>
              </LocalAlert.Header>
              <LocalAlert.Content>{kontroll.error}</LocalAlert.Content>
            </LocalAlert>
          )}
          {kontroll.erMottatt ? (
            <>
              <BodyShort role="status">
                Kontrollen er mottatt. Venter på at lagringen bekreftes.
              </BodyShort>
              <Button type="button" loading={kontroll.isSaving} onClick={neste}>
                Hent status på nytt
              </Button>
            </>
          ) : erMottatt ? (
            <BodyShort role="status">
              Vurderingen er mottatt. Venter på at lagringen bekreftes.
            </BodyShort>
          ) : (
            <>
              <Select
                label="Kan refusjonskravet behandles med dokumentasjonen som er mottatt?"
                value={kontrollvalg}
                onChange={(event) => {
                  setKontrollvalg(event.target.value);
                  setArsaker([]);
                  setArsaksfeil(false);
                }}
                disabled={lagrer}
              >
                <option value="">Velg</option>
                <option value="ja">Ja</option>
                <option value="nei">Nei, arbeidsgiver må sende inn refusjonskravet på nytt</option>
              </Select>
              {kontrollvalg === "ja" && venterPåSluttrapport && sluttrapport.error && (
                <LocalAlert status="warning" role="alert">
                  <LocalAlert.Header>
                    <LocalAlert.Title>Kunne ikke sjekke sluttrapporten</LocalAlert.Title>
                  </LocalAlert.Header>
                  <LocalAlert.Content>Last siden på nytt og prøv igjen.</LocalAlert.Content>
                </LocalAlert>
              )}
              {kontrollvalg === "ja" && venterPåSluttrapport && !sluttrapport.error && (
                <LocalAlert status="warning">
                  <LocalAlert.Header>
                    <LocalAlert.Title>{SLUTTRAPPORT_IKKE_BEKREFTET_TEKST}</LocalAlert.Title>
                  </LocalAlert.Header>
                  <LocalAlert.Content>
                    Refusjonskravet er kontrollert. Det kan godkjennes når sluttrapporten er
                    bekreftet.
                  </LocalAlert.Content>
                </LocalAlert>
              )}
              {kontrollvalg === "ja" && !venterPåSluttrapport && (
                <Button
                  type="button"
                  loading={kontroll.isSaving || sluttrapport.isLoading}
                  onClick={neste}
                >
                  Neste
                </Button>
              )}
              {kontrollvalg === "nei" && (
                <>
                  <CheckboxGroup
                    legend="Beskriv hva arbeidsgiver må rette opp i"
                    value={arsaker}
                    onChange={(verdier) => {
                      setArsaker(
                        REFUSJON_ÅRSAKSREKKEFØLGE.filter((arsak) => verdier.includes(arsak))
                      );
                      setArsaksfeil(false);
                    }}
                    error={arsaksfeil ? "Velg minst én årsak." : undefined}
                    disabled={isSaving}
                  >
                    {REFUSJON_ÅRSAKSREKKEFØLGE.map((arsak) => (
                      <Checkbox key={arsak} value={arsak}>
                        {REFUSJON_ÅRSAKER[arsak].label}
                      </Checkbox>
                    ))}
                  </CheckboxGroup>
                  <VStack gap="space-8">
                    <Label as="p">Tekst som vises til arbeidsgiver</Label>
                    <BodyShort style={{ whiteSpace: "pre-line" }}>
                      {refusjonBeskjed(arsaker)}
                    </BodyShort>
                  </VStack>
                </>
              )}
            </>
          )}
          {(kontrollvalg === "nei" || erMottatt) && (
            <Button
              type="button"
              loading={isSaving}
              disabled={isSaving}
              onClick={() => {
                if (!erMottatt && arsaker.length === 0) {
                  setArsaksfeil(true);
                  return;
                }
                void vurder(refusjon, arsaker);
              }}
            >
              {erMottatt ? "Hent status på nytt" : "Avvis, be arbeidsgiver sende på nytt"}
            </Button>
          )}
        </>
      )}
    </VStack>
  );
}
