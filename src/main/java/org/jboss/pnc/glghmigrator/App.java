package org.jboss.pnc.glghmigrator;

import org.gitlab4j.api.GitLabApi;
import org.jboss.pnc.glghmigrator.gh.Github;
import org.jboss.pnc.glghmigrator.gl.Gitlab;
import org.jboss.pnc.glghmigrator.utis.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class App {

    private static final Logger log = LoggerFactory.getLogger(App.class);


    public static void main(String[] args) {
        log.debug("Application started");
        String ghLogin = args[0];
        String ghToken = args[1];
        String glToken = args[2];
        int numThreads = 10;
        try {
            numThreads = Integer.parseInt(args[3]);
            log.info("Number of threads: {}", numThreads);
        } catch (Exception e) {
            log.error("Not setting the thread number, using default 10.");
        }

        Github github = new Github(ghLogin,ghToken,Constants.GH_ORG_STAGE);
        Gitlab gitlab = new Gitlab(new GitLabApi(Constants.GL_API_URL, glToken), Constants.GL_STAGE_GROUPID);

        //github.removeAllGitHubRepos(Constants.GH_ORG_INTERNAL);

        new Migrator().migrate(gitlab,github,numThreads);
    }
}
