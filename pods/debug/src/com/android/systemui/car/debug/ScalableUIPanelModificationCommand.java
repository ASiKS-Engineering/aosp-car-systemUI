/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.car.debug;

import android.content.Context;

import com.android.car.scalableui.loader.xml.XmlModelLoader;
import com.android.car.scalableui.manager.StateManager;
import com.android.car.scalableui.model.ExternalConfig;
import com.android.car.scalableui.model.PanelState;
import com.android.systemui.dagger.SysUISingleton;

import java.io.PrintWriter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.inject.Inject;

/**
 * Shell command to inject ScalableUI events into the system.
 * Usage: adb shell cmd statusbar carsysui-dump-panel-modification import
 * "/data/local/tmp/my_panel_config.xml"
 */
@SysUISingleton
public class ScalableUIPanelModificationCommand extends CarSystemUIShellCommand {
    private static final String IMPORT_TAG = "import";
    private final XmlModelLoader mXmlModelLoader;

    @Inject
    public ScalableUIPanelModificationCommand(Context context) {
        mXmlModelLoader = new XmlModelLoader(context);
    }

    @Override
    public String getCommandName() {
        return "carsysui-panel-modification";
    }

    @Override
    public void execute(PrintWriter pw, List<String> args) {
        if (args == null || args.size() != 2) {
            pw.println("args size must be 2");
            return;
        }

        String action = args.get(0);
        if (IMPORT_TAG.equals(action)) {
            String configPath = args.get(1);
            pw.println("Adding panel config from path: " + configPath);
            ExternalConfig externalConfig =
                    mXmlModelLoader.createExternalConfig(configPath);
            if (externalConfig != null && !externalConfig.getPanels().isEmpty()) {
                List<PanelState> panelStates = externalConfig.getPanels();
                Map<String, PanelState> idToPanelMap = panelStates.stream()
                        .collect(Collectors.toMap(PanelState::getId, p -> p));
                pw.println("Read Panel state: " + panelStates.size());
                StateManager.reloadPanelState(idToPanelMap);
            } else {
                pw.println("File doesn't contain any panelStates");
            }

        } else {
            pw.println("Invalid action");
        }
    }

    @Override
    public void help(PrintWriter pw) {
        pw.println("Usage: adb shell cmd statusbar " + getCommandName()
                + " " + IMPORT_TAG + " <path_to_xml>");
    }
}
