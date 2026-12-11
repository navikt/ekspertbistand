import { ActionMenu, BodyShort, Box, Button, HStack } from "@navikt/ds-react";
import { type ReactNode, useState } from "react";
import { useNavigate } from "react-router";
import type { AvsluttUtenVedtakArsak, SakDetaljer } from "../hooks/useSak";
import { kanTildeleMegSomSaksbehandler, rolleForOppgave } from "../hooks/useSaker";
import { useTildeling } from "../hooks/useTildeling";
import { useInnloggetAnsatt } from "../tilgang/useTilgang";
import { OVERSIKT_PATH } from "../utils/constants";
import HeaderKnapp from "./HeaderKnapp";
import {
  AVSLUTT_UTEN_VEDTAK_ARSAKER,
  AVSLUTT_UTEN_VEDTAK_TEKSTER,
} from "./avslutt-uten-vedtak/avsluttUtenVedtak";

type Props = {
  sak: SakDetaljer;
  /** Null når en ny handling starter, slik at gammel feil forsvinner. */
  onFeil: (feil: Error | null) => void;
  onAvsluttUtenVedtak: (arsak: AvsluttUtenVedtakArsak) => void;
};

export default function Tildeling({ sak, onFeil, onAvsluttUtenVedtak }: Props) {
  const innloggetAnsatt = useInnloggetAnsatt();
  const navigate = useNavigate();
  const [menyÅpen, setMenyÅpen] = useState(false);
  const saksbehandler = useTildeling(sak.sakId, { onError: onFeil });
  const beslutter = useTildeling(sak.sakId, { rolle: "beslutter", onError: onFeil });

  // Saksbehandler beholder saken mens den er hos beslutter, og kan avslutte den også da.
  const kanAvslutteUtenVedtak =
    !!innloggetAnsatt &&
    sak.saksbehandlerIdent === innloggetAnsatt.id &&
    (sak.status === "UNDER_BEHANDLING" || sak.status === "TIL_BESLUTNING") &&
    sak.kildeTilBehandling === "EKSPERTBISTAND";

  const meny = (behandling: ReactNode, isSaving: boolean) => (
    <ActionMenu open={menyÅpen} onOpenChange={setMenyÅpen}>
      <ActionMenu.Trigger>
        <HeaderKnapp tekst="Meny" åpen={menyÅpen} loading={isSaving} />
      </ActionMenu.Trigger>
      <ActionMenu.Content>
        {behandling && <ActionMenu.Group label="Behandling">{behandling}</ActionMenu.Group>}
        {kanAvslutteUtenVedtak && (
          <ActionMenu.Group label="Avslutt behandling">
            {AVSLUTT_UTEN_VEDTAK_ARSAKER.map((arsak) => (
              <ActionMenu.Item
                key={arsak}
                onSelect={() => {
                  onFeil(null);
                  onAvsluttUtenVedtak(arsak);
                }}
              >
                {AVSLUTT_UTEN_VEDTAK_TEKSTER[arsak].menyvalg}
              </ActionMenu.Item>
            ))}
          </ActionMenu.Group>
        )}
      </ActionMenu.Content>
    </ActionMenu>
  );

  const rolle = rolleForOppgave(sak.oppgavetype);
  // Beslutter for refusjonskravet tildeles i refusjonsfanen. Saken har søknadens beslutter.
  if (!rolle || sak.oppgavetype === "REFUSJON_BESLUTTER") {
    return kanAvslutteUtenVedtak ? meny(null, false) : null;
  }

  const erBeslutter = rolle === "beslutter";
  const { tildelMeg, frigjoer, isSaving } = erBeslutter ? beslutter : saksbehandler;
  const ident = erBeslutter ? sak.beslutterIdent : sak.saksbehandlerIdent;
  const navn = erBeslutter ? sak.beslutterNavn : sak.saksbehandlerNavn;
  const kanTildeleMeg = erBeslutter
    ? sak.kanTildeleMegSomBeslutter
    : kanTildeleMegSomSaksbehandler(sak);
  const erMeg = !!innloggetAnsatt && ident === innloggetAnsatt.id;

  const utfoer = (handling: () => Promise<boolean>) => {
    onFeil(null);
    return handling();
  };

  if (!ident) {
    if (!kanTildeleMeg && !kanAvslutteUtenVedtak) return null;
    return (
      <HStack gap="space-16" align="stretch">
        {kanTildeleMeg && (
          <Box paddingInline="space-0 space-16" asChild>
            <HStack align="center">
              <Button
                size="small"
                variant="secondary"
                loading={isSaving}
                onClick={() => void utfoer(tildelMeg)}
              >
                Tildel meg
              </Button>
            </HStack>
          </Box>
        )}
        {kanAvslutteUtenVedtak && meny(null, isSaving)}
      </HStack>
    );
  }

  const tekst = <BodyShort>{`${erBeslutter ? "Beslutter" : "Saksbehandler"} ${navn}`}</BodyShort>;
  const visFrigjoer = erMeg && !erBeslutter;
  const visOverta = !erMeg && kanTildeleMeg;

  if (!visFrigjoer && !visOverta && !kanAvslutteUtenVedtak) {
    return (
      <Box paddingInline="space-0 space-16" asChild>
        <HStack align="center">{tekst}</HStack>
      </Box>
    );
  }

  const frigjoerOgGåTilOversikten = async () => {
    if (await utfoer(frigjoer)) navigate(OVERSIKT_PATH);
  };

  return (
    <HStack gap="space-16" align="stretch">
      <HStack align="center">{tekst}</HStack>
      {meny(
        (visOverta || visFrigjoer) && (
          <>
            {visOverta && (
              <ActionMenu.Item onSelect={() => void utfoer(tildelMeg)}>
                {erBeslutter ? "Overta som beslutter" : "Overta som saksbehandler"}
              </ActionMenu.Item>
            )}
            {visFrigjoer && (
              <ActionMenu.Item onSelect={() => void frigjoerOgGåTilOversikten()}>
                Frigjør oppgave
              </ActionMenu.Item>
            )}
          </>
        ),
        isSaving
      )}
    </HStack>
  );
}
