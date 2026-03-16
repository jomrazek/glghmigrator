package org.jboss.pnc.glghmigrator.gh;

import org.apache.commons.io.FileUtils;
import org.apache.sshd.common.config.keys.loader.KeyPairResourceLoader;
import org.apache.sshd.common.util.security.SecurityUtils;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.SshTransport;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.transport.sshd.ServerKeyDatabase;
import org.eclipse.jgit.transport.sshd.SshdSessionFactory;
import org.eclipse.jgit.transport.sshd.SshdSessionFactoryBuilder;
import org.gitlab4j.api.models.Project;
import org.jboss.pnc.glghmigrator.Migrator;
import org.jboss.pnc.glghmigrator.utis.Constants;
import org.jboss.pnc.glghmigrator.utis.Utils;
import org.kohsuke.github.GHOrganization;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GitHub;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PublicKey;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Github {

    private static final Logger log = LoggerFactory.getLogger(Github.class);

    private GitHub gitHub;
    private String ghLogin;
    private String ghToken;

    private GHOrganization org;

    public String getGhLogin() {
        return ghLogin;
    }

    public String getGhToken() {
        return ghToken;
    }

    public Github(String ghLogin, String ghToken, String orgName) {
        try {
            this.gitHub = GitHub.connectToEnterpriseWithOAuth(Constants.GH_API_URL, ghLogin, ghToken);
            this.org = gitHub.getOrganization(orgName);
            this.ghLogin = ghLogin;
            this.ghToken = ghToken;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        this.org = org;
    }

    public void migrateGLProject(Project project, String ghName, String folderName, boolean longClone) throws IOException {
        GHRepository ghRepo = org.getRepository(ghName);
        if (ghRepo == null) {
            log.debug("Starting clone: {}", project.getPath());
            Git git = new Utils().cloneGLWithGitProcess(project, folderName, longClone);
            if (git == null) {
                throw new RuntimeException("Failed, git is null " + project.getPathWithNamespace());
            }
            log.debug("Checking if empty repo {}", project.getPath());
            boolean repoEmpty = new Utils().isRepoEmpty(git);
            createGithubRepoAndPush(ghName, project, git, repoEmpty);
            FileUtils.deleteDirectory(new File(folderName));
        } else {
            Migrator.addRepoToMigratedRepos(project, ghRepo);
            log.info("Skipping existing GH project {}", project.getPath());
        }
    }


    public void createGithubRepoAndPush(String ghRepoName, Project project, Git clonedGit, boolean emptyRepo) throws IOException {

        GHRepository ghRepository = null;
        try {
            if (org.getRepository(ghRepoName) == null) {
                log.info("Creating GH repository {}", ghRepoName);
                ghRepository = org.createRepository(ghRepoName).create();
                if (!emptyRepo) {
                    log.debug("Running PUSH to repository: {} - {}", ghRepoName, org.getHtmlUrl());
                    pushToGithub(clonedGit, ghRepository.getHtmlUrl());
                }
                Migrator.addRepoToMigratedRepos(project, ghRepository);
            } else {
                log.info("Repository exists, skipping: {}", ghRepoName);
            }
        } catch (IOException e) {
            log.error("Error while creating repository: {} , error: {}", project.getPathWithNamespace(), e.getStackTrace());
        }
    }

    /**
     * Add GH remote to existing git repository and push repository
     *
     * @param git
     * @param ghUrl
     */
    public void pushToGithub(Git git, URL ghUrl) {
        try {
            git.remoteAdd().setName("github").setUri(new URIish(ghUrl)).call();
        } catch (GitAPIException e) {
            throw new RuntimeException("Failed to add remote for " + ghUrl + "... " + e);
        }
        log.debug("Remote {} added,pushing to github", ghUrl.getPath());
        try {
            git.push().setRemote("github").setPushAll().setPushTags().setForce(true).setCredentialsProvider(new UsernamePasswordCredentialsProvider(ghLogin, ghToken)).call();
        } catch (GitAPIException e) {
            throw new RuntimeException("Failed to push to github for " + ghUrl + "... " + e);
        }
        log.debug("Push completed for {}", ghUrl.getPath());
    }

    public void pushToSSHGithub(Git git, String ghUrl) {
        try {
            git.remoteAdd().setName("github-ssh").setUri(new URIish(ghUrl)).call();
        } catch (GitAPIException | URISyntaxException e) {
            throw new RuntimeException("Failed to add remote for " + ghUrl + "... " + e);
        }
        log.debug("Remote {} added,pushing to github", ghUrl);
        try {
            git.push().setRemote("github-ssh").setPushAll().setPushTags().setForce(true)
                    .setTransportConfigCallback(transport -> {
                        if (transport instanceof SshTransport sshTransport) {
                            try {
                                sshTransport.setSshSessionFactory(getSSHFactory());
                            } catch (GeneralSecurityException e) {
                                throw new RuntimeException(e);
                            } catch (IOException e) {
                                throw new RuntimeException(e);
                            }
                        }
                    })
                    .call();
        } catch (RuntimeException | GitAPIException e) {
            throw new RuntimeException("Failed to push to github for " + ghUrl + "... " + e);
        }
        log.debug("Push completed for {}", ghUrl);
    }

    public void pushToGithubSeq(Git gitLab, Git gitHub, URL ghUrl) {
        try {
            gitLab.remoteAdd().setName("github").setUri(new URIish(ghUrl)).call();
        } catch (GitAPIException e) {
            throw new RuntimeException("Failed to add remote for " + ghUrl + "... " + e);
        }

        Repository repoGH = gitHub.getRepository();
        Map<String, Ref> refsGH = repoGH.getAllRefs();
        Repository repoGL = gitLab.getRepository();
        Map<String, Ref> refsGL = repoGL.getAllRefs();

        Map<String, Ref> missingRefs = new HashMap<>();
        refsGL.entrySet().stream().forEach(e -> {
            if(!refsGH.containsKey(e.getKey())) {
                missingRefs.put(e.getKey(), e.getValue());
            }
        });

        missingRefs.forEach((k, v) -> {
            log.debug("Missing ref: {}:{}", k, v);
        });

        List<Ref> refsToPush = missingRefs.values().stream()
                .filter(ref ->
                        ref.getName().startsWith("refs/heads/") ||
                                ref.getName().startsWith("refs/tags/")
                )
                .toList();
        for (Ref ref : refsToPush) {
            RefSpec spec = new RefSpec(ref.getName() + ":" + ref.getName());

            try {
                gitLab.push().setRemote("github").setRefSpecs(spec).setForce(true).setCredentialsProvider(new UsernamePasswordCredentialsProvider(ghLogin, ghToken)).call();
                log.debug("Push completed for repo: {} spec: {}", ghUrl, ref.getName());
            } catch (GitAPIException e) {
                log.error("Failed to push to github for " + ghUrl + "... " + e);
                return;
            }
        }
        log.info("Push completed for {}", ghUrl);

    }

    /**
     * THIS WILL REMOVE ALL REPOSITORIES in specified GH organization. Method intended for testing. USE WITH CAUTION!!!
     *
     * @throws IOException
     */
    public void removeAllGitHubRepos(String orgId) {
        try {
            Map<String, GHRepository> allRepos = org.getRepositories();
            for (GHRepository repo : allRepos.values()) {
                if (!repo.getName().equals("akridl-pnc-api") && !repo.getName().equals("akridl-mvn-empty")) {
                    log.info("removing {}", repo.getName());
                    repo.delete();
                } else {
                    log.info("NOT removing {}", repo.getName());
                }
            }
            log.info("Removing ./tmp/");
            File file = new File("./tmp/");
            FileUtils.deleteDirectory(file);
        } catch (IOException e) {
            log.error("Removal of all repos failed: ", e);
        }
    }

    public void removeSpecificGitHubRepo(String repositoryName) throws IOException {
        GHRepository ghRepository = org.getRepository(repositoryName);
        log.info("Removing {}", ghRepository.getHtmlUrl());
        ghRepository.delete();
    }

    private SshdSessionFactory getSSHFactory() throws GeneralSecurityException, IOException {
        Path keyPath = Path.of("./ssh/key");

        KeyPairResourceLoader loader = SecurityUtils.getKeyPairResourceParser();
        Iterable<KeyPair> keyPairs =
                loader.loadKeyPairs(null, keyPath, null);

        return new SshdSessionFactoryBuilder()
                .setServerKeyDatabase((sshDir, knownHostsFile) -> new ServerKeyDatabase() {

                    @Override
                    public List<PublicKey> lookup(String s, InetSocketAddress inetSocketAddress, Configuration configuration) {
                        return java.util.Collections.emptyList();
                    }

                    @Override
                    public boolean accept(String s, InetSocketAddress inetSocketAddress, PublicKey publicKey, Configuration configuration, CredentialsProvider credentialsProvider) {
                        return true;
                    }
                })
                .setPreferredAuthentications("publickey")
                .setHomeDirectory(new File("/tmp"))
                .setSshDirectory(new File("/tmp"))
                .setDefaultKeysProvider(session -> keyPairs)
                .build(null);
    }

}
