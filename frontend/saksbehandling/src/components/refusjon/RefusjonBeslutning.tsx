import { CheckmarkIcon } from "@navikt/aksel-icons";
import {
  BodyShort,
  Button,
  Detail,
  Heading,
  HStack,
  LocalAlert,
  Tag,
  Textarea,
  TextField,
  VStack,
} from "@navikt/ds-react";
import {
  type RefusjonStatusDto,
  useRefusjonBeslutning,
  useRefusjonBeslutterTildeling,
} from "../../hooks/useRefusjon";
import type { SakDetaljer } from "../../hooks/useSak";
import { useInnloggetAnsatt } from "../../tilgang/useTilgang";
import Beslutterhandlinger from "../beslutning/Beslutterhandlinger";
import RefusjonVurderingKort from "./RefusjonVurderingKort";
import RefusjonVurderingsbrev from "./RefusjonVurderingsbrev";

type Props = {
  sak: SakDetaljer;
  refusjon: RefusjonStatusDto;
};

const formatTidspunkt = (iso: string) =>
  new Intl.DateTimeFormat("nb-NO", { dateStyle: "long", timeStyle: "short" }).format(new Date(iso));

function Opplysning({ label, verdi }: { label: string; verdi: string }) {
  return (
    <VStack gap="space-2">
      <Detail weight="semibold">{label}</Detail>
      <Detail>{verdi}</Detail>
    </VStack>
  );
}

function ReduserteOpplysninger({ refusjon }: { refusjon: RefusjonStatusDto }) {
  const vurdering = refusjon.vedtak ?? refusjon.forelopigVurdering;
  if (!vurdering || vurdering.utfall === "GODKJENN") return null;
  return (
    <>
      {vurdering.utfall === "GODKJENN_REDUSERT" && (
        <TextField label="Korrigert beløp" value={vurdering.godkjentBelopKroner} readOnly />
      )}
      <Textarea
        label={
          vurdering.utfall === "AVSLAA"
            ? "Begrunnelse for avslaget"
            : "Arbeidsgiver - tilpass begrunnelse"
        }
        description="Teksten blir synlig i brevet til arbeidsgiver."
        value={
          vurdering.begrunnelseArbeidsgiver ??
          refusjon.forelopigVurdering?.begrunnelseArbeidsgiver ??
          ""
        }
        readOnly
      />
    </>
  );
}

export function RefusjonGodkjent({ sak, refusjon }: Props) {
  const avslatt = refusjon.vedtak?.utfall === "AVSLAA";
  return (
    <VStack gap="space-16" padding="space-16" paddingBlock="space-32">
      <HStack gap="space-8" justify="space-between" align="center">
        <Heading level="2" size="xsmall">
          {avslatt
            ? "Refusjonskrav avslått"
            : refusjon.vedtak?.utfall === "GODKJENN_REDUSERT"
              ? "Refusjonskrav godkjent med redusert beløp"
              : "Refusjonskrav godkjent"}
        </Heading>
        <Tag
          size="small"
          variant="moderate"
          data-color={avslatt ? "danger" : "success"}
          icon={avslatt ? undefined : <CheckmarkIcon aria-hidden />}
        >
          {avslatt ? "Avslått" : "Godkjent"}
        </Tag>
      </HStack>
      {refusjon.vedtak && (
        <Opplysning
          label={avslatt ? "Avslått av" : "Godkjent av"}
          verdi={`${refusjon.vedtak.fattetAvNavn} ${formatTidspunkt(refusjon.vedtak.fattetTidspunkt)}`}
        />
      )}
      {refusjon.forelopigVurdering && (
        <Opplysning
          label="Foreløpig vurdering av"
          verdi={`${refusjon.forelopigVurdering.innstiltAvNavn} ${formatTidspunkt(
            refusjon.forelopigVurdering.sendtTidspunkt
          )}`}
        />
      )}
      <RefusjonVurderingKort sak={sak} refusjon={refusjon} tittelNivå="h3" />
      <ReduserteOpplysninger refusjon={refusjon} />
      <RefusjonVurderingsbrev
        sakId={sak.sakId}
        refusjonskravId={refusjon.refusjonskravId}
        versjon={refusjon.vedtak?.forelopigVurderingVersjon ?? null}
        fattet={true}
      />
    </VStack>
  );
}

/** Kravet er `TIL_BESLUTNING`. Beslutter på kravet får handlingene, andre ser vurderingen. */
export function RefusjonTilBeslutning({ sak, refusjon }: Props) {
  const innloggetAnsatt = useInnloggetAnsatt();
  const beslutning = useRefusjonBeslutning(sak.sakId);
  const tildeling = useRefusjonBeslutterTildeling(sak.sakId);
  const vurdering = refusjon.forelopigVurdering;
  const erBeslutter = !!innloggetAnsatt && refusjon.beslutterIdent === innloggetAnsatt.id;

  return (
    <VStack gap="space-16" padding="space-16" paddingBlock="space-32">
      <Heading level="2" size="xsmall">
        {erBeslutter
          ? "Foreløpig vurdering til godkjenning"
          : "Foreløpig vurdering sendt til beslutter"}
      </Heading>
      {vurdering && (
        <Opplysning
          label="Sendt av"
          verdi={`${vurdering.innstiltAvNavn} ${formatTidspunkt(vurdering.sendtTidspunkt)}`}
        />
      )}
      {refusjon.beslutterNavn && <Opplysning label="Beslutter" verdi={refusjon.beslutterNavn} />}
      <RefusjonVurderingKort sak={sak} refusjon={refusjon} tittelNivå="h3" />
      <ReduserteOpplysninger refusjon={refusjon} />
      <RefusjonVurderingsbrev
        sakId={sak.sakId}
        refusjonskravId={refusjon.refusjonskravId}
        versjon={vurdering?.versjon ?? null}
        fattet={false}
      />
      {!erBeslutter && refusjon.kanTildeleMegSomBeslutter && (
        <VStack gap="space-8" align="start">
          {tildeling.error && (
            <LocalAlert status="error" role="alert">
              <LocalAlert.Header>
                <LocalAlert.Title>Kunne ikke tildele deg refusjonskravet</LocalAlert.Title>
              </LocalAlert.Header>
              <LocalAlert.Content>{tildeling.error.message}</LocalAlert.Content>
            </LocalAlert>
          )}
          <Button
            type="button"
            variant="secondary"
            size="small"
            loading={tildeling.isSaving}
            onClick={() => void tildeling.tildelMeg(refusjon.refusjonskravId)}
          >
            Tildel meg som beslutter
          </Button>
        </VStack>
      )}
      {erBeslutter && vurdering && (
        <Beslutterhandlinger
          forelopigVedtakVersjon={vurdering.versjon}
          erInhabil={vurdering.innstiltAvIdent === innloggetAnsatt?.id}
          inhabilTekst="Du sendte den foreløpige vurderingen og kan ikke fatte vedtak om refusjonskravet."
          godkjennTekst={vurdering.utfall === "AVSLAA" ? "Avslå refusjonskrav" : "Godkjenn"}
          onGodkjenn={() => void beslutning.godkjenn(refusjon, vurdering.versjon)}
          onReturner={(input) => beslutning.returner(refusjon, input)}
          isSaving={beslutning.isSaving}
          error={beslutning.error}
          nullstillFeil={beslutning.nullstillFeil}
        />
      )}
      {erBeslutter && !vurdering && (
        <BodyShort>Fant ikke den foreløpige vurderingen. Last siden på nytt.</BodyShort>
      )}
    </VStack>
  );
}
