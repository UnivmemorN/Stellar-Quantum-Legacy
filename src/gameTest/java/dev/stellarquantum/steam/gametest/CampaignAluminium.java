package dev.stellarquantum.steam.gametest;

import net.minecraft.gametest.framework.GameTestSequence;

final class CampaignAluminium {

    private CampaignAluminium() {
    }

    static void append(GameTestSequence q, CampaignStock s) {
        CampaignAluminiumEndpoints.appendSapphires(q, s);
        CampaignCoils.append(q, s);
        CampaignBlast.append(q, s);
        CampaignAluminiumEndpoints.appendPlates(q, s);
    }
}
